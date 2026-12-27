plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.indirx.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.indirx.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 17
        versionName = "1.0.0"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }
    val localTestKey = rootProject.file("test-signing/indirx-debug.keystore")
    val persistentKey = System.getenv("INDIRX_SIGNING_STORE")
    if (!persistentKey.isNullOrBlank()) {
        val releaseKey = signingConfigs.create("release") {
            storeFile = file(persistentKey)
            storeType = "PKCS12"
            storePassword = requireNotNull(System.getenv("INDIRX_SIGNING_PASSWORD"))
            keyAlias = "indirx"
            keyPassword = storePassword
        }
        buildTypes.getByName("release").signingConfig = releaseKey
    }
    if (localTestKey.exists()) {
        signingConfigs { getByName("debug") { storeFile = localTestKey } }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { buildConfig = true }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Conscrypt uses the host locale to look up its Windows native library.
        unitTests.all {
            it.systemProperty("user.language", "en")
            it.systemProperty("user.country", "US")
        }
    }
    packaging { jniLibs.useLegacyPackaging = true; resources.excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*") }
}
dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")
}
