import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Play upload key, kept outside the repo. Path comes from FREE_ISLAND_KEYSTORE or ~/.config/free-island/keystore.properties.
val keystoreProps = file(System.getenv("FREE_ISLAND_KEYSTORE") ?: "${System.getProperty("user.home")}/.config/free-island/keystore.properties")
    .takeIf { it.exists() }
    ?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }

// A Play bundle signed with the debug key is rejected at upload and can never update the Play build.
if (keystoreProps == null && gradle.startParameter.taskNames.any { "bundle" in it.lowercase() }) {
    throw GradleException("No upload key: put keystore.properties in ~/.config/free-island or set FREE_ISLAND_KEYSTORE")
}

android {
    namespace = "dev.abhibansal.freeisland"
    compileSdk = 36
    defaultConfig {
        applicationId = "dev.abhibansal.freeisland"
        minSdk = 34
        targetSdk = 36
        testInstrumentationRunner = "dev.abhibansal.freeisland.IslandChecks"
        versionCode = 8
        versionName = "1.3.3"
    }
    signingConfigs {
        if (keystoreProps != null) create("upload") {
            storeFile = file(keystoreProps.getProperty("storeFile"))
            storePassword = keystoreProps.getProperty("storePassword")
            keyAlias = keystoreProps.getProperty("keyAlias")
            keyPassword = keystoreProps.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            // The git revision AGP embeds would change the APK size with the checkout, and the size limit is exact.
            vcsInfo.include = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Without the upload key (other machines, sideload builds) fall back to the local debug key.
            signingConfig = signingConfigs.findByName("upload") ?: signingConfigs.getByName("debug")
        }
        // Dogfood build from tools/nightly.sh: installs beside the Play app, named "Free Island Nightly".
        create("nightly") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".nightly"
            versionNameSuffix = "-nightly"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    // Island and kindOf are plain Kotlin; Live merely references Android types, so stubs are enough.
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("androidx.palette:palette-ktx:1.0.0")
    implementation("com.google.android.material:material:1.14.0")
    implementation("com.google.zxing:core:3.5.4")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
}
