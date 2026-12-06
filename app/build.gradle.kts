import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val keystorePropertiesFile: File = rootProject.file("local.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
}

android {
    signingConfigs {
        create("release") {
            storeFile = file(keystoreProperties["SIGNING_STORE_FILE"] as String)
            storePassword = keystoreProperties["SIGNING_STORE_PASSWORD"] as String
            keyAlias = keystoreProperties["SIGNING_KEY_ALIAS"] as String
            keyPassword = keystoreProperties["SIGNING_KEY_PASSWORD"] as String
        }
    }

    namespace = "io.github.itsmelissadev.swiftsense"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.itsmelissadev.swiftsense"
        minSdk = 26
        targetSdk = 37
        versionCode = 40
        versionName = "1.3.1"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            isJniDebuggable = false
            buildConfigField("boolean", "IS_PLAY_STORE", "false")

            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )

            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            isDebuggable = true
            isJniDebuggable = true
            buildConfigField("boolean", "IS_PLAY_STORE", "false")

            signingConfig = signingConfigs.getByName("release")
        }
        create("releasePlayStore") {
            initWith(getByName("release"))
            versionNameSuffix = "-playstore"
            matchingFallbacks += listOf("release")
            buildConfigField("boolean", "IS_PLAY_STORE", "true")
        }
        create("debugPlayStore") {
            initWith(getByName("debug"))
            versionNameSuffix = "-playstore"
            matchingFallbacks += listOf("debug")
            buildConfigField("boolean", "IS_PLAY_STORE", "true")
        }
    }

    sourceSets {
        getByName("debugPlayStore") {
            manifest.srcFile("src/playStore/AndroidManifest.xml")
        }
        getByName("releasePlayStore") {
            manifest.srcFile("src/playStore/AndroidManifest.xml")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/LICENSE.md"
            excludes += "/META-INF/LICENSE.md"
            excludes += "META-INF/NOTICE.md"
            excludes += "/META-INF/NOTICE.md"
            excludes += "META-INF/INDEX.LIST"
            excludes += "/META-INF/INDEX.LIST"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    implementation(libs.adb.kt)
}