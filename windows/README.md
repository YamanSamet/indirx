# İndirX 1.0.0 · Windows

İndirX, videoları veya yalnızca seslerini seçtiğin klasöre kaydeden Türkçe bir masaüstü uygulamasıdır. Tek bir bağlantıyla çalışabilir, bir çalma listesinden birkaç öğeyi seçebilir veya tüm listeyi sırayla indirebilirsin.

## Kurulum

Windows 10 22H2 (19045) veya Windows 11 ve x64 işlemci gerekir. Her iki paket de .NET çalışma ortamını, yt-dlp, FFmpeg, ffprobe ve Deno’yu içerir.

| Paket | Nasıl kullanılır? |
| --- | --- |
| [Windows Setup](https://github.com/YamanSamet/indirx/releases/download/v1.0.0/IndirX-1.0.0-Windows-x64-Setup.exe) | Kurulum sihirbazını çalıştır. Başlat menüsüne kısayol eklenir. Masaüstü kısayolu isteğe bağlıdır. |
| [Windows Portable](https://github.com/YamanSamet/indirx/releases/download/v1.0.0/IndirX-1.0.0-Windows-x64-Portable.exe) | EXE dosyasını doğrudan aç. İlk açılışta dosyalar `%LOCALAPPDATA%\IndirX\Portable` altına çıkarılır. |

Paketlerde Authenticode imzası yoktur. Windows SmartScreen bu nedenle uyarı gösterebilir. Dosyayı [resmî sürüm sayfasından](https://github.com/YamanSamet/indirx/releases/tag/v1.0.0) al. PowerShell’de `Get-FileHash .\DOSYA_ADI.exe -Algorithm SHA256` komutunu kendi dosya adınla çalıştırıp sonucu aynı adlı `.sha256` dosyasıyla karşılaştırabilirsin.

## İlk indirme

1. Bağlantıyı üst alana yapıştır. **İçerikleri bul** düğmesine tıkla veya **Enter** tuşuna bas.
2. Tek içerik otomatik seçilir. Birden fazla sonuç varsa kutuları işaretle. **Tümünü seç**, ekranın dışında kalan sonuçları da kapsar. **Tümünü kaldır** seçimleri temizler.
3. **Video** ya da **Ses** seçeneğini ve dosya biçimini belirle. Bu tercihleri bağlantıyı eklemeden önce de yapabilirsin. Uygulama ses ve video için son seçtiğin biçimleri ayrı ayrı hatırlar.
4. Kayıt yerini kontrol et. Varsayılan klasör `%USERPROFILE%\Downloads\IndirX` dizinidir. Başka bir konum için **Kayıt klasörünü seç** düğmesine tıkla.
5. Alttaki indirme düğmesine tıkla. İşlem sürerken ilerlemeyi izleyebilir veya **İptal** ile durdurabilirsin. Kaydı tamamlanan dosyalar korunur.

Pencerenin genişliği 760 birimdir. Yüksekliği içeriğe ve kullanılabilir ekran alanına göre en fazla 660 birime çıkar. Uzun listede fare tekerleğini veya sağdaki çubuğu kullan. Seçimlerin korunur. Windows sürümü bir çalma listesinin ilk 500 öğesini tarar.

- **Video:** MP4, MKV, WEBM, MOV, AVI, FLV.
- **Ses:** MP3, M4A, FLAC, OPUS, OGG, WAV, AAC, ALAC.

Kalite kaynağa bağlıdır. Dosya seçilen biçime dönüştürülürken geçici disk alanı gerekir. Aynı adla kayıt varsa yeni dosyanın adına `(1)`, `(2)` gibi bir sayı eklenir. Bir öğede hata olursa indirme kuyruktaki sonraki öğeyle devam eder.

## Tercihler ve güncellemeler

- Biçim ve klasör tercihleri `%LOCALAPPDATA%\IndirX\settings.json` içinde saklanır. Uygulama bağlantı ve indirme geçmişini oturumlar arasında tutmaz.
- İndirX açılışta ve etkin kullanım sırasında uygulama ve indirme aracı güncellemelerini denetler. Kurulum için onay ister. Uygulama güncellemesinde Setup dosyasının adresi, boyutu ve SHA-256 değeri kontrol edilir.
- Portable kullanırken uygulama güncellemesini kabul etmek Setup’ı başlatır. Kurulumsuz devam etmek için yeni Portable dosyasını indir.
- Kurulu sürümü Windows **Ayarlar → Uygulamalar** bölümünden kaldırabilirsin. Kaldırma işlemi indirdiğin medyayı silmez.

## Kaynaktan derleme

Windows’ta .NET 10 SDK ile depo kökünden çalıştır:

```powershell
powershell -ExecutionPolicy Bypass -File windows/build.ps1
```

Setup üretmek ve kurulum, açılış ve kaldırma testlerini çalıştırmak için Inno Setup 6 kurulu bir sistemde `-Installer` ekle. Çıktılar `artifacts/windows/dist/` altına yazılır. Araç sürümleri, kaynak adresleri ve SHA-256 değerleri `windows/tools.lock.json` içinde sabitlenmiştir.

[Proje ve destek](https://github.com/YamanSamet/indirx) · [Doğrulama](https://github.com/YamanSamet/indirx/blob/v1.0.0/DOGRULAMA.md) · [Üçüncü taraf lisansları](https://github.com/YamanSamet/indirx/blob/v1.0.0/windows/THIRD_PARTY_NOTICES.md)
