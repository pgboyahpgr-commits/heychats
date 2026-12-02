import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// A real upload key keeps upgrades installable across builds. The keystore and its passwords stay
// out of version control; without them (CI, fresh clones) the debug key is used so builds still run.
val uploadKey = rootProject.file("keystore.properties")
val hasUploadKey = uploadKey.exists()
val uploadKeyProps = Properties().apply {
    if (hasUploadKey) uploadKey.inputStream().use { load(it) }
}

android {
    namespace = "com.heychats"
    compileSdk = 35

    signingConfigs {
        if (hasUploadKey) {
            create("release") {
                storeFile = rootProject.file(uploadKeyProps.getProperty("storeFile"))
                storePassword = uploadKeyProps.getProperty("storePassword")
                keyAlias = uploadKeyProps.getProperty("keyAlias")
                keyPassword = uploadKeyProps.getProperty("keyPassword")
            }
        }
    }

    defaultConfig {
        applicationId = "com.heychats"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.3"
        vectorDrawables { useSupportLibrary = true }
    }

    buildTypes {
        release {
            // R8 removes the unused icons, Compose runtime and reflective glue that made the
            // unsplit APK 284 MB; resource shrinking drops the rest.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Real upload key when keystore.properties exists; otherwise the debug key so the
            // slim APK can still be side-loaded.
            signingConfig = if (hasUploadKey) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    // One APK per ABI instead of a 284 MB universal one. The MediaPipe, LiteRT-LM and ONNX
    // Runtime native libraries are ~65 MB each per architecture, so this is the biggest win.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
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
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES")
        jniLibs.useLegacyPackaging = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.navigation:navigation-compose:2.8.4")
    implementation("androidx.documentfile:documentfile:1.0.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // On-device LLM (Gemma / LiteRT .task & .litertlm models)
    implementation("com.google.mediapipe:tasks-genai:0.10.35")
    implementation("com.google.mediapipe:tasks-core:0.10.35")
    // LiteRT-LM: the maintained runtime for .litertlm, with conversation state + GPU/NPU builds.
    // Pinned to 0.19.1: 0.20.0 ships Java 25 bytecode that this AGP's dexer cannot read.
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.19.1")

    // On-device Stable Diffusion (ONNX). 1.20 miscomputed the fused
    // SkipLayerNormalization in SD 1.5 UNets ("Missing Input: …norm2.weight");
    // 1.32 runs the same graph correctly.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")

    // Hugging Face search + downloads
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Offline OCR for scanned PDFs and images (bundled Latin model, no Play Services download)
    implementation("com.google.mlkit:text-recognition:16.0.0")

    testImplementation("junit:junit:4.13.2")
}
