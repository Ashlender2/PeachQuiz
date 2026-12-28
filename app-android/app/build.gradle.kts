plugins {
    id("com.android.application")
}

android {
    namespace = "app.quiz.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.quiz.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 3
        versionName = "1.2.0"
    }

    signingConfigs {
        create("release") {
            storeFile = file("../release.keystore")
            storePassword = "quizapp123"
            keyAlias = "quiz"
            keyPassword = "quizapp123"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    // Reuse the shared backend sources directly (pure Java core + Android repository).
    sourceSets["main"].java.srcDirs(
        "../../core/src/main/java",
        "../../android/src/main/java"
    )
    buildFeatures { viewBinding = false }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.0.4")
}
