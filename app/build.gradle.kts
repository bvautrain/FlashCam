plugins {
    id("com.android.application")
}

android {
    namespace = "dev.flashcam.torchcamera"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.flashcam.torchcamera"
        minSdk = 23
        targetSdk = 35
        versionCode = 5
        versionName = "1.3.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
}
