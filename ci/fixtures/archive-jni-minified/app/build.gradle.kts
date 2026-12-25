plugins { id("com.android.application") version "9.5.3" }
android {
    namespace = "com.decopa.erkvision.jnifixture"
    compileSdk = 37
    compileSdkMinor = 1
    buildToolsVersion = "37.0.0"
    defaultConfig {
        applicationId = "com.decopa.erkvision.jnifixture"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "1.0-test"
        ndk { abiFilters += "x86_64" }
    }
    buildTypes {
        named("release") {
            isMinifyEnabled = true
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
}
dependencies { implementation(project(":adapter")) }
