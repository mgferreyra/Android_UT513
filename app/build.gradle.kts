plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "ar.com.sotec.ut513"
    compileSdk = 34

    defaultConfig {
        applicationId = "ar.com.sotec.ut513"
        minSdk = 24          // Android 7.0
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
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
    kotlinOptions {
        jvmTarget = "17"
    }
}

// Sin dependencias externas: solo SDK de Android + stdlib de Kotlin.
dependencies {
    testImplementation("junit:junit:4.13.2")
}
