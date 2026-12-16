plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "pk.shakeel.budget"
    compileSdk = 36

    defaultConfig {
        applicationId = "pk.shakeel.budget"
        minSdk = 26
        targetSdk = 36
        versionCode = 16
        versionName = "1.15"
    }

    // "site" = APK on budget.learnfastacademy.site (self-updating); "play" = Google Play AAB (updated by Play).
    flavorDimensions += "store"
    productFlavors {
        create("site") { dimension = "store" }
        create("play") { dimension = "store" }
    }

    // Release signing comes from environment variables, so the key never lives in the repo:
    // BUDGET_KEYSTORE (path to .jks), BUDGET_KS_PASS, BUDGET_KEY_ALIAS (default "budget").
    val ks = System.getenv("BUDGET_KEYSTORE")
    if (ks != null) {
        signingConfigs {
            create("release") {
                storeFile = file(ks)
                storePassword = System.getenv("BUDGET_KS_PASS")
                keyAlias = System.getenv("BUDGET_KEY_ALIAS") ?: "budget"
                keyPassword = System.getenv("BUDGET_KS_PASS")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (ks != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
