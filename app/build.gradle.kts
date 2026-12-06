import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    id("kotlin-parcelize")
}

// Load keystore properties from local.properties or environment variables
val keystoreProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")
if (localPropertiesFile.exists()) {
    keystoreProperties.load(localPropertiesFile.inputStream())
}

fun getKeystoreProperty(key: String): String? {
    return keystoreProperties.getProperty(key) ?: System.getenv(key)
}

android {
    namespace = "com.donotnotify.donotnotify"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.nico.notifilter"
        minSdk = 24
        targetSdk = 36
        // NotiFilter: upstream versionCode x 100 + fork build, so every fork build upgrades in place.
        versionCode = 6602
        versionName = "7.4-nf.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // NotiFilter release key: never stored in the repo. CI writes the keystore from the
        // NF_KEYSTORE_B64 secret to NF_KEYSTORE_FILE; locally it can come from local.properties.
        create("notifilter") {
            val storeFilePath = getKeystoreProperty("NF_KEYSTORE_FILE")
            if (storeFilePath != null && file(storeFilePath).exists()) {
                storeFile = file(storeFilePath)
                storePassword = getKeystoreProperty("NF_KEYSTORE_PASSWORD")
                keyAlias = getKeystoreProperty("NF_KEY_ALIAS")
                keyPassword = getKeystoreProperty("NF_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Signed only with the NotiFilter key. Without it the release APK stays unsigned
            // (CI checks on branches); it never falls back to upstream's public GitHub key.
            val notifilterConfig = signingConfigs.getByName("notifilter")
            signingConfig = if (notifilterConfig.storeFile != null) notifilterConfig else null
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3) // Explicitly added Material3 dependency
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.gson)
    implementation(libs.accompanist.systemuicontroller)
    implementation(libs.material)
    implementation(libs.androidx.work.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
