plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// Firebase configuration is supplied by each developer/CI environment.
// Do not require google-services.json for builds that do not use live Firebase.
if (file("google-services.json").isFile) {
    apply(plugin = "com.google.gms.google-services")
}

android {
    namespace = "com.example"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.aistudio.careerpilot.vynwkq"
        minSdk = 24
        targetSdk = 36
        versionCode = 2
        versionName = "1.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // UTP's default /sdcard/Android/media output directory is not writable by
        // the emulator shell on the Android 15 CI image. Use the shell-writable
        // Download directory so result collection does not crash instrumentation.
        testInstrumentationRunnerArguments["additionalTestOutputDir"] = "/sdcard/Download/career-hub-instrumentation"
    }

    // No credentials means an unsigned verification bundle. Never substitute a debug key.
    val uploadSettings = listOf(
        "RELEASE_STORE_FILE", "RELEASE_STORE_PASSWORD", "RELEASE_KEY_ALIAS", "RELEASE_KEY_PASSWORD"
    ).associateWith { name ->
        providers.gradleProperty(name).orElse(providers.environmentVariable(name)).orNull
    }
    if (uploadSettings.values.any { it != null }) {
        require(uploadSettings.values.all { !it.isNullOrBlank() }) {
            "Release signing requires all four nonblank RELEASE_* settings."
        }
        val uploadStore = rootProject.file(uploadSettings.getValue("RELEASE_STORE_FILE")!!).canonicalFile
        val uploadAlias = uploadSettings.getValue("RELEASE_KEY_ALIAS")!!
        require(uploadStore.isFile && !uploadStore.name.equals("debug.keystore", ignoreCase = true) &&
            !uploadAlias.trim().equals("androiddebugkey", ignoreCase = true)) {
            "Provide an existing upload keystore and a non-debug key alias."
        }
        signingConfigs.create("release") {
            storeFile = uploadStore
            storePassword = uploadSettings.getValue("RELEASE_STORE_PASSWORD")
            keyAlias = uploadAlias
            keyPassword = uploadSettings.getValue("RELEASE_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    kotlinOptions {
        jvmTarget = "21"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)

    // Networking & Serialization for Gemini REST API + Google Search Grounding
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)

    // Firebase & Auth
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)

    // Jetpack Credential Manager for Google Sign-In
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)

    // Room persistence
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // DataStore Preferences
    implementation(libs.androidx.datastore.preferences)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    debugImplementation(libs.androidx.ui.tooling)
}
