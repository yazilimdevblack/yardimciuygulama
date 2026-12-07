package com.gorusum.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabel
import com.google.mlkit.vision.label.ImageLabeler
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : ComponentActivity() {

    private enum class ScanMode { OBJECTS, TEXT, BOTH }

    private lateinit var previewView: PreviewView
    private lateinit var statusText: TextView
    private lateinit var resultTitle: TextView
    private lateinit var resultDetail: TextView
    private lateinit var objectsButton: Button
    private lateinit var textButton: Button
    private lateinit var bothButton: Button
    private lateinit var repeatButton: Button
    private lateinit var torchButton: Button
    private lateinit var pauseButton: Button

    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private val isProcessing = AtomicBoolean(false)
    @Volatile private var scanningEnabled = true
    @Volatile private var scanMode = ScanMode.OBJECTS
    private var lastFrameTime = 0L
    private var cameraProvider: ProcessCameraProvider? = null
    private var activeCamera: Camera? = null
    private var torchEnabled = false

    private val imageLabeler: ImageLabeler by lazy {
        ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
    }
    private val textRecognizer: TextRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var latestAnnouncement = "Kamerayı açıp bir nesneye doğru tut."
    private var lastSpokenKey = ""
    private var lastSpeechTime = 0L

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startCamera()
        } else {
            showStatus("KAMERA İZNİ GEREKLİ")
            resultTitle.text = "Kamera izni verilmedi."
            resultDetail.text = "Görüşüm'ün tanıma yapabilmesi için kamera izni gerekir. Ayarlardan izin verebilirsin."
            speak("Kamera izni verilmedi. Uygulamayı kullanmak için kamera izni gerekiyor.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)
        applySystemBarInsets()

        bindViews()
        configureButtons()
        configureSpeech()
        selectMode(ScanMode.OBJECTS)

        if (hasCameraPermission()) {
            startCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }


    private fun applySystemBarInsets() {
        val root = findViewById<View>(android.R.id.content).getChildAt(0) ?: return
        val initialLeft = root.paddingLeft
        val initialTop = root.paddingTop
        val initialRight = root.paddingRight
        val initialBottom = root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(
                initialLeft + bars.left,
                initialTop + bars.top,
                initialRight + bars.right,
                initialBottom + bars.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }

    private fun bindViews() {
        previewView = findViewById(R.id.previewView)
        statusText = findViewById(R.id.statusText)
        resultTitle = findViewById(R.id.resultTitle)
        resultDetail = findViewById(R.id.resultDetail)
        objectsButton = findViewById(R.id.objectsButton)
        textButton = findViewById(R.id.textButton)
        bothButton = findViewById(R.id.bothButton)
        repeatButton = findViewById(R.id.repeatButton)
        torchButton = findViewById(R.id.torchButton)
        pauseButton = findViewById(R.id.pauseButton)

        previewView.scaleType = PreviewView.ScaleType.FILL_CENTER
        previewView.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
    }

    private fun configureButtons() {
        objectsButton.setOnClickListener { selectMode(ScanMode.OBJECTS) }
        textButton.setOnClickListener { selectMode(ScanMode.TEXT) }
        bothButton.setOnClickListener { selectMode(ScanMode.BOTH) }
        repeatButton.setOnClickListener {
            if (latestAnnouncement.isNotBlank()) speak(latestAnnouncement)
        }
        torchButton.setOnClickListener { toggleTorch() }
        pauseButton.setOnClickListener {
            scanningEnabled = !scanningEnabled
            pauseButton.text = if (scanningEnabled) "DURAKLAT" else "DEVAM ET"
            showStatus(if (scanningEnabled) "TARAMA AÇIK" else "TARAMA DURDU")
            if (!scanningEnabled) {
                resultDetail.text = "Tarama duraklatıldı. Devam etmek için DEVAM ET düğmesine dokun."
            } else {
                resultDetail.text = "Kameradaki görüntü yeniden analiz ediliyor."
            }
            speak(if (scanningEnabled) "Tarama başladı." else "Tarama duraklatıldı.")
        }
    }

    private fun configureSpeech() {
        textToSpeech = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = textToSpeech
                val languageStatus = engine?.setLanguage(Locale("tr", "TR"))
                ttsReady = languageStatus != TextToSpeech.LANG_MISSING_DATA &&
                    languageStatus != TextToSpeech.LANG_NOT_SUPPORTED && languageStatus != null
                if (ttsReady) {
                    engine?.setSpeechRate(0.92f)
                    engine?.setPitch(1.0f)
                } else {
                    runOnUiThread {
                        resultDetail.text = "Telefonunda Türkçe ses paketi bulunamadı. Android'in Metin Okuma ayarlarından Türkçe ses yükleyebilirsin."
                    }
                }
            }
        }
    }

    private fun selectMode(mode: ScanMode) {
        scanMode = mode
        lastSpokenKey = ""
        val active = getColor(R.color.navy)
        val inactive = getColor(R.color.white)
        val selectedBackground = R.drawable.bg_button_active
        val normalBackground = R.drawable.bg_button

        objectsButton.setBackgroundResource(if (mode == ScanMode.OBJECTS) selectedBackground else normalBackground)
        textButton.setBackgroundResource(if (mode == ScanMode.TEXT) selectedBackground else normalBackground)
        bothButton.setBackgroundResource(if (mode == ScanMode.BOTH) selectedBackground else normalBackground)
        objectsButton.setTextColor(if (mode == ScanMode.OBJECTS) active else inactive)
        textButton.setTextColor(if (mode == ScanMode.TEXT) active else inactive)
        bothButton.setTextColor(if (mode == ScanMode.BOTH) active else inactive)

        val modeName = when (mode) {
            ScanMode.OBJECTS -> "Nesne tanıma seçildi."
            ScanMode.TEXT -> "Yazı okuma seçildi."
            ScanMode.BOTH -> "Nesne tanıma ve yazı okuma seçildi."
        }
        resultTitle.text = when (mode) {
            ScanMode.OBJECTS -> "Kameradaki nesneleri arıyorum."
            ScanMode.TEXT -> "Okunabilecek yazıları arıyorum."
            ScanMode.BOTH -> "Nesneleri ve yazıları arıyorum."
        }
        resultDetail.text = "Telefonunu sabit tut. Sonuçlar birkaç saniye içinde burada görünür."
        if (this::statusText.isInitialized) showStatus("${mode.name} MODU")
        speak(modeName)
    }

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun startCamera() {
        showStatus("KAMERA AÇILIYOR")
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                cameraProvider = provider

                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }

                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            android.util.Size(640, 480),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                        )
                    )
                    .build()

                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                analysis.setAnalyzer(cameraExecutor) { imageProxy -> analyzeFrame(imageProxy) }

                provider.unbindAll()
                activeCamera = provider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
                showStatus("TARAMA AÇIK")
                resultTitle.text = "Kamera hazır."
                resultDetail.text = "Nesne, yazı veya ikisi modunu seç. Sonucu TEKRAR SÖYLE düğmesiyle yeniden dinleyebilirsin."
            } catch (exception: Exception) {
                showStatus("KAMERA HATASI")
                resultTitle.text = "Kamera başlatılamadı."
                resultDetail.text = "Telefon kamerasının başka bir uygulamada açık olmadığını kontrol edip Görüşüm'ü yeniden başlat."
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun analyzeFrame(imageProxy: ImageProxy) {
        val now = SystemClock.elapsedRealtime()
        if (!scanningEnabled || now - lastFrameTime < 1300L || !isProcessing.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }
        lastFrameTime = now

        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            isProcessing.set(false)
            return
        }

        try {
            val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
            val tasks = mutableListOf<Task<*>>()
            val modeForFrame = scanMode

            if (modeForFrame == ScanMode.OBJECTS || modeForFrame == ScanMode.BOTH) {
                val labelTask = imageLabeler.process(inputImage)
                tasks.add(labelTask)
                labelTask.addOnSuccessListener { labels -> showObjectLabels(labels) }
                labelTask.addOnFailureListener {
                    runOnUiThread { resultDetail.text = "Nesneler tanınırken sorun oluştu. Kamerayı farklı açıdan tutmayı dene." }
                }
            }

            if (modeForFrame == ScanMode.TEXT || modeForFrame == ScanMode.BOTH) {
                val textTask = textRecognizer.process(inputImage)
                tasks.add(textTask)
                textTask.addOnSuccessListener { recognizedText -> showRecognizedText(recognizedText.text) }
                textTask.addOnFailureListener {
                    runOnUiThread { resultDetail.text = "Yazı okunamadı. Telefonu yazıya yaklaştırıp sabit tutmayı dene." }
                }
            }

            Tasks.whenAllComplete(tasks).addOnCompleteListener(cameraExecutor) {
                imageProxy.close()
                isProcessing.set(false)
            }
        } catch (exception: Exception) {
            imageProxy.close()
            isProcessing.set(false)
        }
    }

    private fun showObjectLabels(labels: List<ImageLabel>) {
        val bestLabels = labels
            .filter { it.confidence >= 0.58f }
            .sortedByDescending { it.confidence }
            .take(3)
            .map { translateLabel(it.text) }
            .distinct()

        runOnUiThread {
            if (bestLabels.isEmpty()) {
                resultTitle.text = "Henüz net bir nesne tanıyamadım."
                resultDetail.text = "Biraz daha aydınlık ortamda kamerayı nesneye doğru tutmayı dene."
                return@runOnUiThread
            }
            val joined = bestLabels.joinToString(", ")
            resultTitle.text = "Görüntüde şunlar olabilir:"
            resultDetail.text = joined
            announceWhenChanged("Görüntüde $joined olabilir.", "objects:$joined")
        }
    }

    private fun showRecognizedText(rawText: String) {
        val cleaned = rawText
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(360)

        runOnUiThread {
            if (cleaned.isBlank()) {
                resultTitle.text = "Okunabilecek yazı bulamadım."
                resultDetail.text = "Yazıyı kadraja al, ışığı artır ve telefonu sabit tut."
                return@runOnUiThread
            }
            resultTitle.text = "Okunabilen yazı:"
            resultDetail.text = cleaned
            announceWhenChanged(cleaned, "text:${cleaned.lowercase(Locale("tr", "TR"))}")
        }
    }

    private fun translateLabel(label: String): String {
        val key = label.lowercase(Locale.ENGLISH).trim()
        val translations = mapOf(
            "person" to "kişi", "people" to "insanlar", "human" to "kişi",
            "chair" to "sandalye", "table" to "masa", "bottle" to "şişe",
            "water bottle" to "su şişesi", "cup" to "bardak", "mug" to "kupa",
            "book" to "kitap", "paper" to "kâğıt", "computer" to "bilgisayar",
            "laptop" to "dizüstü bilgisayar", "mobile phone" to "cep telefonu",
            "cell phone" to "cep telefonu", "phone" to "telefon", "door" to "kapı",
            "window" to "pencere", "stairs" to "merdiven", "car" to "araba",
            "vehicle" to "araç", "bicycle" to "bisiklet", "bus" to "otobüs",
            "motorcycle" to "motosiklet", "dog" to "köpek", "cat" to "kedi",
            "plant" to "bitki", "flower" to "çiçek", "tree" to "ağaç",
            "food" to "yiyecek", "fruit" to "meyve", "banana" to "muz",
            "apple" to "elma", "orange" to "portakal", "bread" to "ekmek",
            "bowl" to "kâse", "plate" to "tabak", "shoe" to "ayakkabı",
            "backpack" to "sırt çantası", "bag" to "çanta", "bicycle wheel" to "bisiklet tekerleği",
            "television" to "televizyon", "remote control" to "kumanda",
            "keyboard" to "klavye", "mouse" to "bilgisayar faresi", "clock" to "saat",
            "watch" to "kol saati", "light" to "ışık", "lamp" to "lamba"
        )
        return translations[key] ?: label.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
    }

    private fun announceWhenChanged(message: String, key: String) {
        latestAnnouncement = message
        if (key == lastSpokenKey) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastSpeechTime < 2600L) return
        lastSpokenKey = key
        lastSpeechTime = now
        speak(message)
    }

    private fun speak(message: String) {
        latestAnnouncement = message
        if (!ttsReady) return
        textToSpeech?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "gorusum-${System.currentTimeMillis()}")
    }

    private fun toggleTorch() {
        val camera = activeCamera
        if (camera == null || !camera.cameraInfo.hasFlashUnit()) {
            resultDetail.text = "Bu telefonda kullanılabilir kamera flaşı bulunamadı."
            speak("Bu telefonda flaş bulunamadı.")
            return
        }
        torchEnabled = !torchEnabled
        camera.cameraControl.enableTorch(torchEnabled)
            .addListener({
                runOnUiThread {
                    torchButton.text = if (torchEnabled) "FENERİ KAPAT" else "FENER AÇ"
                }
            }, ContextCompat.getMainExecutor(this))
    }

    private fun showStatus(text: String) {
        if (this::statusText.isInitialized) statusText.text = text
    }

    override fun onDestroy() {
        cameraProvider?.unbindAll()
        if (torchEnabled) activeCamera?.cameraControl?.enableTorch(false)
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        imageLabeler.close()
        textRecognizer.close()
        cameraExecutor.shutdown()
        super.onDestroy()
    }
}
