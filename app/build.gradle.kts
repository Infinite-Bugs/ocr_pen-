plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.infinitebugs.ocrpen"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.infinitebugs.ocrpen"
        minSdk = 31
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"

        // Phones only. Keeps the APK smaller (the UVC and ML Kit libraries ship native code).
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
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

    buildFeatures {
        viewBinding = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.lifecycle.livedata)

    implementation(libs.mlkit.text.recognition)
    implementation(libs.uvcandroid)

    testImplementation(libs.junit)
}
