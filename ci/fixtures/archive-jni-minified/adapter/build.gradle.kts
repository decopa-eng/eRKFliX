plugins { id("com.android.library") version "9.5.3" }
android {
    namespace = "dev.jdtech.jellyfin.player.local.archive.fixture"
    compileSdk = 37
    compileSdkMinor = 1
    buildToolsVersion = "37.0.0"
    ndkVersion = "28.2.13676358"
    defaultConfig {
        minSdk = 28
        ndk { abiFilters += "x86_64" }
        consumerProguardFiles("archive-descriptor-consumer-rules.pro")
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
}
