plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.haji.safebrowser"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.haji.safebrowser"
        minSdk = 29
        targetSdk = 36
        versionCode = 6
        versionName = "5.0"
    }
    val ks = System.getenv("KEYSTORE_FILE")
    if (ks != null) signingConfigs.create("release") {
        storeFile = file(ks)
        storeType = "pkcs12"
        storePassword = System.getenv("KEYSTORE_PASSWORD")
        keyAlias = "safebrowser"
        keyPassword = System.getenv("KEYSTORE_PASSWORD")
    }
    buildTypes {
        getByName("debug") { isDebuggable = false }
        getByName("release") { signingConfig = signingConfigs.findByName("release") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { jvmToolchain(17) }
