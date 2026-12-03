plugins {
    id("com.android.application")
}

android {
    namespace = "com.snapmovie.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.snapmovie.app"
        minSdk = 29          // Android 10 and newer
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.activity:activity:1.9.3")
    implementation("androidx.core:core:1.13.1")
    implementation("androidx.webkit:webkit:1.12.1")
}
