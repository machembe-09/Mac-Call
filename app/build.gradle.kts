import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "tz.mac.home"
    compileSdk = 35

    defaultConfig {
        applicationId = "tz.mac.home"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0) + 1
        versionName = "1." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
    }

    // Ufunguo wa kusaini: kutoka keystore.properties au GitHub Secrets.
    // Ufunguo uleule lazima utumike kila mara, la sivyo toleo jipya halitasakinishwa juu ya la zamani.
    val keyProps = Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    val storePath = keyProps.getProperty("storeFile") ?: System.getenv("KEYSTORE_FILE")
    val hasKey = storePath != null && rootProject.file(storePath).exists()

    signingConfigs {
        if (hasKey) {
            create("mac") {
                storeFile = rootProject.file(storePath!!)
                storePassword = keyProps.getProperty("storePassword") ?: System.getenv("KEYSTORE_PASSWORD")
                keyAlias = keyProps.getProperty("keyAlias") ?: System.getenv("KEY_ALIAS") ?: "macsms"
                keyPassword = keyProps.getProperty("keyPassword") ?: System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasKey) signingConfig = signingConfigs.getByName("mac")
        }
        debug {
            if (hasKey) signingConfig = signingConfigs.getByName("mac")
        }
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

