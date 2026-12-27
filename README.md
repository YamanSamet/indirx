<p align="center">
  <img src="docs/indirx-logo.png" width="84" height="84" alt="İndirX logosu">
</p>

<h1 align="center">İndirX</h1>
<p align="center">Android ve Windows için Türkçe video ve ses indirme uygulaması</p>

<p align="center">
  <a href="https://github.com/YamanSamet/indirx/releases/download/v1.0.0/IndirX-1.0.0.apk"><strong>Android APK</strong></a> ·
  <a href="https://github.com/YamanSamet/indirx/releases/download/v1.0.0/IndirX-1.0.0-Windows-x64-Setup.exe"><strong>Windows Setup</strong></a> ·
  <a href="https://github.com/YamanSamet/indirx/releases/download/v1.0.0/IndirX-1.0.0-Windows-x64-Portable.exe"><strong>Windows Portable</strong></a>
</p>

İndirX ile bir videoyu görüntüsüyle kaydedebilir, yalnızca sesini alabilir veya bir çalma listesinden istediğin bölümleri seçebilirsin. Bağlantıyı yapıştır, sonuçları incele ve dosyaların hangi biçimde, hangi klasöre kaydedileceğine karar ver.

![Android ve Windows’ta aynı çalma listesinden iki içerik seçilmiş. İndirme biçimi Ses ve WAV.](docs/indirx.png)

## Hangi dosyayı indirmeliyim?

| Cihaz | İndirX v1.0.0 | Kurulum |
| --- | --- | --- |
| Android 8.0 ve üzeri | [APK indir](https://github.com/YamanSamet/indirx/releases/download/v1.0.0/IndirX-1.0.0.apk) | APK’yı aç ve Android’in kurulum adımlarını izle. |
| Windows 10 22H2 veya Windows 11, x64 | [Setup indir](https://github.com/YamanSamet/indirx/releases/download/v1.0.0/IndirX-1.0.0-Windows-x64-Setup.exe) | Kurulum sihirbazını çalıştır. İndirX’i Başlat menüsünden açabilirsin. |
| Aynı Windows sistemlerinde kurulum yapmadan kullanım | [Portable indir](https://github.com/YamanSamet/indirx/releases/download/v1.0.0/IndirX-1.0.0-Windows-x64-Portable.exe) | Tek EXE dosyasını aç. İlk çalıştırmada uygulama dosyaları kullanıcı klasörüne çıkarılır. |

Windows için iki paketten birini seçmen yeterli. Gerekli araçlar pakete dahildir. Windows dosyalarında Authenticode imzası bulunmadığından SmartScreen uyarı verebilir. [Sürüm sayfasında](https://github.com/YamanSamet/indirx/releases/tag/v1.0.0) her kurulum dosyasının yanında bütünlüğünü kontrol etmek için bir `.sha256` dosyası bulunur.

## İlk dosyanı kaydet

1. **Bağlantı ekle.** YouTube veya Instagram’dan indirme iznin olan bir içeriğin bağlantısını kopyala ve **Yapıştır** düğmesine bas. Android’de paylaşım menüsünden İndirX’i de seçebilirsin.
2. **İçerikleri bul.** Sonuçlar bağlantının hemen altında açılır. Windows’ta bağlantı alanındayken **Enter** tuşunu kullanabilirsin.
3. **İndireceklerini seç.** Tek sonuç otomatik seçilir. Çalma listesinde istediğin satırları işaretle veya **Tümünü seç** düğmesini kullan. Yanındaki sayaç toplam ve seçili içerik sayısını gösterir.
4. **Ses veya video biçimini belirle.** Görüntü için **Video → MP4**, yalnızca ses için **Ses → MP3** iyi bir başlangıçtır. Tercihlerini bağlantıyı eklemeden önce de yapabilir, seçimlerini kaybetmeden değiştirebilirsin.
5. **Klasörü seç ve indir.** Android’de kayıt klasörüne yazma izni ver. Windows’ta varsayılan konum `%USERPROFILE%\Downloads\IndirX` klasörüdür. En alttaki indirme düğmesine bas. Birden çok öğe seçtiğinde düğmede kaç içeriğin indirileceğini görürsün.

**Örnek:** Bir eğitim listesinin 2. ve 9. derslerini çevrimdışı dinlemek için yalnızca bu iki satırı işaretle. **Ses → MP3** seç, kayıt klasörünü kontrol et ve **2 içerik indir** düğmesine bas. Dersler liste sırasıyla ayrı dosyalara kaydedilir.

## Uzun listeler

Liste kendi alanında kayar. Android’de parmağınla, Windows’ta fare tekerleğiyle gezinebilirsin. Hızlıca başka bir bölüme geçmek için sağdaki mavi çubuğu sürükle. Ekran dışına çıkan satırların seçimleri korunur. **Tümünü seç** bulunan bütün öğeleri kapsar; **Tümünü kaldır** seçimleri temizler. Windows bir çalma listesinin ilk 500 öğesini tarar.

[Uzun bir listenin iki cihazdaki görünümü](docs/indirx-liste.png)

## Dosya biçimleri

| Tür | Seçenekler |
| --- | --- |
| Video | MP4, MKV, WEBM, MOV, AVI, FLV |
| Ses | MP3, M4A, FLAC, OPUS, OGG, WAV, AAC, ALAC |

İndirX, kaynağın sunduğu en iyi kaliteyi almaya çalışır. Dönüştürme, kaynakta bulunmayan ayrıntıları geri getirmez. Uygun ses biçimlerinde varsa kapak görseli de eklenir. Uygulama ses ve video için seçtiğin biçimleri ayrı ayrı hatırlar.

## Sık sorulan sorular

**İndirmeyi durdurursam ne olur?** İşlem sırasında ilerlemeyi izleyebilir ve iptal edebilirsin. Kaydı tamamlanan dosyalar klasörde kalır. Aynı isimde bir dosya varsa yeni dosyanın adına sayı eklenir.

**Bir içerik neden görünmüyor?** Bağlantıyı ve erişim durumunu kontrol et. Özel, üyelik isteyen veya erişimi kısıtlı içerikler kullanılamayabilir. Platformların erişim kuralları zamanla değişebilir.

**Bilgilerim nerede saklanır?** Biçim ve klasör tercihleri cihazda tutulur. Uygulama bağlantıları ve indirme geçmişini yeni oturuma taşımaz. İçerik aramak ve indirmek için ilgili hizmete, güncelleme denetimleri için GitHub’a bağlanır.

**Nasıl güncellerim?** İndirX, uygulama ve indirme aracı güncellemelerini denetler ve uygulamadan önce onay ister. Dosyaları [en son sürümden](https://github.com/YamanSamet/indirx/releases/latest) elle de indirebilirsin.

## Destek ve geliştirme

[Sorun bildir](https://github.com/YamanSamet/indirx/issues/new) · [Android kaynak kodu](app/) · [Windows kılavuzu](windows/README.md) · [Derleme ve doğrulama](DOGRULAMA.md)

Sorun bildirirken işletim sistemini, İndirX sürümünü, seçtiğin biçimi ve hata mesajını belirt. Kişisel bilgileri, özel bağlantıları ve klasör yollarını paylaşma.

İndirX bağımsız bir açık kaynak projesidir. Yalnızca indirme hakkına sahip olduğun içerikler için kullan ve ilgili hizmetin kurallarına uy.

Uygulama kodu [GPL-3.0-or-later](LICENSE) lisanslıdır. [Android indirme kitaplığı](https://github.com/junkfood02/youtubedl-android), [yt-dlp](https://github.com/yt-dlp/yt-dlp), [FFmpeg](https://ffmpeg.org/) ve [Windows paketindeki diğer bileşenler](windows/THIRD_PARTY_NOTICES.md) kendi lisanslarına tabidir.
