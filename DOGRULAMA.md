# İndirX v1.0.0 · Derleme ve doğrulama

İki platformun kaynakları aynı [v1.0.0 etiketinde](https://github.com/YamanSamet/indirx/tree/v1.0.0) bulunur. [Sürüm sayfasındaki](https://github.com/YamanSamet/indirx/releases/tag/v1.0.0) üç paketin her biri için bir SHA-256 dosyası sağlanır.

## İndirilen paketi kontrol etme

PowerShell’de dosyanın bulunduğu klasörü açıp aşağıdaki komutu çalıştır. APK yerine kontrol etmek istediğin EXE dosyasının adını da yazabilirsin.

```powershell
Get-FileHash .\IndirX-1.0.0.apk -Algorithm SHA256
```

Çıkan değeri sürüm sayfasındaki aynı adlı `.sha256` dosyasının ilk sütunuyla karşılaştır. Büyük ve küçük harf farkı önemli değildir. Değerler uyuşmuyorsa dosyayı çalıştırma. SHA-256 indirilen kopyanın bütünlüğünü denetler. Windows EXE dosyalarında Authenticode imzası yoktur.

## Android

- Uygulama kimliği: `com.indirx.app` · sürüm: `1.0.0` · sürüm kodu: `17` · minimum Android: `8.0` (API 26).
- Mimariler: `arm64-v8a`, `armeabi-v7a`, `x86_64`.
- Dağıtım sertifikasının SHA-256 parmak izi: `6a385b34fd043e1afca952548258d76b06e431e463160f542fadffbc5e9ad41f`. Bu değer APK dosyasının SHA-256 değerinden farklıdır.

JDK 17, Android SDK 35 ve Build Tools 35.0.0 ile depo kökünden:

```powershell
.\gradlew.bat :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease
python scripts/check_extractors.py
```

`release` derlemesi [imzalama ayarları](test-signing/README.md) verilmediğinde imzasızdır. Resmî APK, GitHub Actions içinde kalıcı anahtarla imzalanır. `apksigner verify --print-certs IndirX-1.0.0.apk` komutu imzayı ve sertifika parmak izini gösterir.

[Android iş akışı](https://github.com/YamanSamet/indirx/actions/workflows/android.yml) bağlantı doğrulama, içerik seçimi, liste kaydırma, kuyruk sırası, klasör seçimi ve güncelleme denetimlerini çalıştırır. Ayrıca lint, paket içindeki çözücüler ve APK imzası kontrol edilir.

## Windows

Windows x64, .NET 10 SDK ve Inno Setup 6 ile depo kökünden:

```powershell
powershell -ExecutionPolicy Bypass -File windows/build.ps1 -Installer
```

[Windows iş akışı](https://github.com/YamanSamet/indirx/actions/workflows/windows.yml) iş mantığı testlerini çalıştırır. Paketlenen araçları doğrular, kısa bir test sesini MP3’e dönüştürür, uygulamayı açar ve sonuç alanını 1–7 ve 500 öğeyle sınar. Liste başlığı, seçim sayacı, fare tekerleği, kaydırma çubuğu ve tercihlerin konumu denetlenir. Setup için kurulum, açılış ve kaldırma; Portable için art arda iki açılış test edilir.

## Kapsam

Otomatik kontroller örnek verilerle çalışır. Fiziksel Android cihazında kurulum ve yükseltme, gerçek internet bağlantısıyla uçtan uca medya indirme ve tüm cihazlarda oynatma uyumluluğu ayrıca sınanmalıdır. Kaynak hizmetin erişim koşulları indirme sonucunu etkileyebilir.
