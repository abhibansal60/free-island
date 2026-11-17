// Test tool: posts real notifications of every kind Free Island handles. Not shipped.
plugins {
    id("com.android.application") version "8.13.0"
    id("org.jetbrains.kotlin.android") version "2.0.21"
}

android {
    namespace = "dev.abhibansal.poster"
    compileSdk = 36
    defaultConfig {
        applicationId = "dev.abhibansal.poster"
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
