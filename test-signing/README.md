# Android imzalama

GitHub Actions, `ANDROID_SIGNING_KEYSTORE` ve `ANDROID_SIGNING_PASSWORD` gizli değerlerini kullanır. `release` derlemesi için PKCS12 dosyasının yolu `INDIRX_SIGNING_STORE`, parolası `INDIRX_SIGNING_PASSWORD` ile Gradle’a aktarılır. Anahtarın takma adı `indirx` olarak ayarlanmıştır.

Anahtarı ve parolayı depoya eklemeyin. Güvenli bir yedeğini depo dışında tutun. Mevcut bir kurulumun güncellenebilmesi için uygulama kimliği ve imzalama anahtarı aynı kalmalı, sürüm kodu artmalıdır.

İmzalama ayarları olmadan `assembleRelease` imzasız paket oluşturur. Yerel `assembleDebug` derlemesi `test-signing/indirx-debug.keystore` varsa onu, yoksa Android’in varsayılan test anahtarını kullanır. Bu dosyalar dağıtım için kullanılmaz.
