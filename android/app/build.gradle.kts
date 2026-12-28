import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// The signing key stays outside the repository. Without this file the release build is unsigned.
val signingFile = providers.environmentVariable("AI_CALL_NOTES_SIGNING").orNull?.let(::file)?.takeIf { it.isFile }

android {
    namespace = "com.purpleindustries.aicallnotes"
    compileSdk = libs.versions.compileSdk.get().toInt()
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.purpleindustries.aicallnotes"
        minSdk = 31
        targetSdk = 36
        versionCode = 3
        versionName = "2.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        val oauthClientId = providers.environmentVariable("AI_CALL_NOTES_GOOGLE_CLIENT_ID").orElse("").get()
        if (!oauthClientId.matches(Regex("[A-Za-z0-9._-]*"))) {
            throw GradleException("AI_CALL_NOTES_GOOGLE_CLIENT_ID contains unsupported characters")
        }
        buildConfigField("String", "GOOGLE_OAUTH_CLIENT_ID", "\"$oauthClientId\"")
        // AppAuth brings its own activity that receives the answer from Google.
        manifestPlaceholders["appAuthRedirectScheme"] = "com.purpleindustries.aicallnotes"
    }

    // One small file per processor type. The speech library alone is about 40 MB for each.
    splits.abi {
        isEnable = true
        reset()
        include("arm64-v8a", "x86_64")
        isUniversalApk = false
    }
    signingConfigs {
        if (signingFile != null) create("release") {
            val values = Properties().apply { signingFile.inputStream().use(::load) }
            storeFile = signingFile.resolveSibling(values.getProperty("file"))
            storePassword = values.getProperty("password")
            keyAlias = values.getProperty("alias")
            keyPassword = values.getProperty("password")
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging.resources.excludes += "META-INF/{AL2.0,LGPL2.1}"
}

dependencies {
    implementation(files("libs/sherpa-onnx-2.0.4.aar"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.work.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.foundation)
    implementation(libs.appauth)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    debugImplementation(libs.compose.ui.tooling)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
