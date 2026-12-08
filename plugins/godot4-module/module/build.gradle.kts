import java.io.File
import java.util.Properties

// Project-bundled signing key (signing/keystore.properties). Every release must use
// the same key so users can update in place.
// This module is its own Gradle build (rootProject = plugins/<name>-module), so the
// signing material lives two levels up, in the repository root.
val repoRoot: File = rootProject.projectDir.parentFile?.parentFile ?: rootProject.projectDir
val signingProps = Properties().apply {
    val f = File(repoRoot, "signing/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val signingStoreFile = signingProps.getProperty("storeFile")
    ?.let { File(repoRoot, it) }
    ?.takeIf { it.exists() }

// Fail loudly instead of shipping an unsigned release APK (that is what happened in
// v1.3.1: the key was missing, the signingConfig was skipped and the APKs were not
// installable at all).
val signingRequired = (project.findProperty("requireSigning") as String?)?.toBoolean() ?: false
if (signingStoreFile == null) {
    val msg = "RPGForge signing key not found: signing/keystore.properties -> " +
        signingProps.getProperty("storeFile")
    if (signingRequired) throw GradleException(msg) else logger.warn("WARNING: $msg — release APKs will be UNSIGNED")
}

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.rpgforge.module.godot4"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.rpgforge.module.godot4"
        minSdk = 26
        targetSdk = 35
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 107
        versionName = (project.findProperty("versionName") as String?) ?: "1.4.0"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }

        // Which Godot 4 runtime is inside libs/godot4.aar. A custom 4.6/4.7 template
        // built with disable_path_overrides=no is passed with
        //   -PgodotEngineLabel=4.7.2 -PgodotMaxMinor=7
        val engineLabel = (project.findProperty("godotEngineLabel") as String?) ?: "4.5.2"
        val maxMinor = (project.findProperty("godotMaxMinor") as String?) ?: "5"
        buildConfigField("String", "GODOT_ENGINE_LABEL", "\"$engineLabel\"")
        buildConfigField("int", "GODOT_MAX_MINOR", maxMinor)
    }

    signingConfigs {
        create("rpgforge") {
            if (signingStoreFile != null) {
                storeFile = signingStoreFile
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            if (signingStoreFile != null) signingConfig = signingConfigs.getByName("rpgforge")
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    buildFeatures {
        buildConfig = true
    }

    // The companion modules are separate APKs and cannot see the launcher's classes,
    // so the shared RPGForge storage layout (Saves / Patches / Games) is compiled in
    // from a byte-identical copy: plugins/<name>-module/module/src/main/java/.../RpgForgeStorage.kt
    sourceSets {
        getByName("main") {
            java.srcDirs(
                "src/main/java",
                "src/main/kotlin"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(files("../libs/godot4.aar"))
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.core:core-ktx:1.15.0")
}
