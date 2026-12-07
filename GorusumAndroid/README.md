# GÖRÜŞÜM — Android uygulama projesi

Görme engelli veya az gören kişilere günlük işlerinde yardımcı olmayı hedefleyen bir Android uygulaması başlangıcıdır.

## İlk sürümde bulunanlar

- Arka kameradan canlı görüntü.
- ML Kit görüntü etiketleme ile fotoğraftaki genel nesne/kategori tahminleri.
- ML Kit Latin alfabesi metin tanıma ile kameradaki yazıları okuma.
- Android Metin Okuma (TTS) ile Türkçe sesli bildirim.
- Nesne, yazı ve ikisini birlikte tarama modları.
- Son sonucu tekrar seslendirme, kamera flaşı ve taramayı duraklatma/devam ettirme.
- Büyük, yüksek kontrastlı, dokunması kolay kontroller.

## Önemli sınırlar

Bu sürüm **yol bulma veya engelden kaçınma sistemi değildir**. Kameradan nesneye olan uzaklığı ölçmez, kaldırım/merdiven/araç güvenliğini doğrulamaz ve her nesneyi doğru tanıma garantisi vermez. Dışarıda beyaz baston, rehber köpek veya insan desteğinin yerine kullanılmamalıdır. Yarışma demosunda da bu sınırlar açıkça anlatılmalıdır.

Görüntü analizi uygulamanın içine eklenen ML Kit modelleriyle cihaz üzerinde yapılır. Uygulama fotoğraf veya video kaydetmez ve bir sunucuya göndermez. Türkçe sesin çalışması için telefonda Türkçe metin okuma sesi bulunmalıdır. İlk Gradle eşitlemesi ve APK derlemesi için bilgisayarın internet bağlantısı gerekir; uygulama çalışma sırasında görüntüleri internet üzerinden göndermez.

## Android Studio ile APK oluşturma

1. ZIP dosyasını bilgisayarında bir klasöre çıkar.
2. Android Studio'yu açıp **Open** seçeneğiyle `GorusumAndroid` klasörünü seç.
3. Android SDK Platform 36 ve JDK 17 yüklü değilse Android Studio'nun SDK Manager / Gradle önerilerini takip ederek kur.
4. Gradle eşitlemesinin bitmesini bekle. İlk eşitlemede AndroidX, CameraX ve ML Kit paketleri indirilir.
5. Telefonunda geliştirici seçenekleri ve USB hata ayıklama açıksa telefonu USB ile bağlayabilirsin. İlk test için gerçek Android telefon kullanılması önerilir.
6. APK üretmek için **Build → Build Bundle(s) / APK(s) → Build APK(s)** seç.
7. Android Studio, oluşturulan APK'nın konumunu bildirecektir. Genellikle `app/build/outputs/apk/debug/app-debug.apk` yolundadır.

Yayın için imzalı sürüm oluşturmak istersen Android Studio'da **Build → Generate Signed Bundle / APK** yolunu kullan. İmzalama anahtarını güvenli sakla; kimseyle paylaşma.

## İlk kullanım

1. Uygulamayı aç ve kamera iznini ver.
2. **NESNE** modunda kamerayı bir nesneye çevir.
3. **YAZI OKU** modunda yazıyı kadraja alıp telefonu sabit tut.
4. **İKİSİ** modunda iki özelliği birlikte dene.
5. Son duyuruyu yeniden duymak için **TEKRAR SÖYLE** düğmesine bas.

## Yarışma demosu için önerilen testler

- Farklı ışık koşullarında nesne etiketi tutarlılığını gözlemle.
- Büyük puntolu Türkçe ve İngilizce yazıları okut.
- Yanlış veya belirsiz sonuçlarda uygulamanın kesin konuşmadığını göster.
- Kamera izni reddedilince uygulamanın düzgün açıklama verdiğini kontrol et.
- Flaş bulunmayan telefonlarda uygulamanın çökmediğini doğrula.

## Teknik bilgiler

- Paket adı: `com.gorusum.app`
- Minimum Android: API 23 (Android 6.0)
- Derleme SDK: 36
- Java/Kotlin hedefi: 17
- CameraX: 1.6.2
- ML Kit Image Labeling: 17.0.9 (pakete ekli model)
- ML Kit Text Recognition: 16.0.1 (pakete ekli model)

Bu ZIP bir Android Studio kaynak projesidir; içinde önceden derlenmiş APK bulunmaz. APK'yı kendi bilgisayarında Android Studio ile oluşturabilirsin.
