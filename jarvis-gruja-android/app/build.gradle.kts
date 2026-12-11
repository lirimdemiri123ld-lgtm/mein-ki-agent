plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val runNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "ch.lirim.jarvisgruja"
    compileSdk = 36

    defaultConfig {
        // Eigene App-ID: albanisches Jarvis für Gruja, unabhängig von Jarvis 2.0.
        applicationId = "ch.lirim.jarvisgruja"
        minSdk = 31
        targetSdk = 35
        versionCode = runNumber
        versionName = "1.0.$runNumber"
    }

    signingConfigs {
        create("gruja") {
            storeFile = file("jarvisgruja.keystore")
            storePassword = "gruja2pw"
            keyAlias = "jarvisgruja"
            keyPassword = "gruja2pw"
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("gruja")
        }
        getByName("debug") {
            signingConfig = signingConfigs.getByName("gruja")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
