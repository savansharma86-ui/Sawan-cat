import java.io.File
import java.io.FileInputStream
import java.util.Properties
import java.util.UUID

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.sawan.cutiee"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.sawan.cutiee"
        minSdk = 24
        targetSdk = 35
        versionCode = 2
        versionName = "2.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            // Vosk ships native libvosk.so binaries for these ABIs.
            abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86_64", "x86")
        }
    }

    val keystorePropsFile = rootProject.file("keystore.properties")
    val keystoreProps = Properties().apply {
        if (keystorePropsFile.exists()) {
            FileInputStream(keystorePropsFile).use { load(it) }
        }
    }

    val releaseStorePath = System.getenv("ANDROID_KEYSTORE_PATH")
        ?: keystoreProps.getProperty("storeFile")
    val releaseStorePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
        ?: keystoreProps.getProperty("storePassword")
    val releaseKeyAlias = System.getenv("ANDROID_KEY_ALIAS")
        ?: keystoreProps.getProperty("keyAlias")
    val releaseKeyPassword = System.getenv("ANDROID_KEY_PASSWORD")
        ?: keystoreProps.getProperty("keyPassword")
    val hasReleaseSigning =
        !releaseStorePath.isNullOrBlank() &&
            !releaseStorePassword.isNullOrBlank() &&
            !releaseKeyAlias.isNullOrBlank() &&
            !releaseKeyPassword.isNullOrBlank() &&
            File(releaseStorePath).exists()

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = File(releaseStorePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // Keep Vosk model assets uncompressed so unpacking is fast and safe.
        noCompress += listOf("mdl", "fst", "ie", "mat", "stats", "dubm", "conf", "txt", "bin")
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/INDEX.LIST",
                "META-INF/DEPENDENCIES"
            )
        }
    }
}

// Automatically writes a UUID file if the user extracted vosk-model-small-hi-0.22 into assets/model-hi
// (either flat or inside one nested vosk-model-small-hi-0.22 subfolder) so StorageService.unpack() stays synced.
val generateVoskModelUuid by tasks.registering {
    val candidates = listOf(
        file("src/main/assets/model-hi"),
        file("src/main/assets/model-hi/vosk-model-small-hi-0.22")
    )
    doLast {
        for (dir in candidates) {
            val hasModel = File(dir, "am").exists() && File(dir, "conf").exists() && File(dir, "graph").exists()
            val uuidFile = File(dir, "uuid")
            if (hasModel && !uuidFile.exists()) {
                uuidFile.writeText(UUID.randomUUID().toString())
                logger.lifecycle("Generated Vosk model uuid at ${uuidFile.path}")
            }
        }
    }
}

tasks.named("preBuild") {
    dependsOn(generateVoskModelUuid)
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-service:2.8.7")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Real on-device offline speech / wake-word engine (Apache-2.0)
    // Explicit @aar packaging prevents Gradle JVM .jar conflict with JNA.
    implementation("net.java.dev.jna:jna:5.18.1@aar")
    implementation("com.alphacephei:vosk-android:0.3.75@aar")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
