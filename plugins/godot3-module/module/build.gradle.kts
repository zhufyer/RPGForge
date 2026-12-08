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
    namespace = "com.rpgforge.module.godot3"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.rpgforge.module.godot3"
        minSdk = 26
        targetSdk = 35
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 108
        versionName = (project.findProperty("versionName") as String?) ?: "1.5.1"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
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

    // Shared RPGForge storage layout (Saves / Patches / Games) is compiled into this
    // module too — companion APKs cannot reference the launcher's classes.
    sourceSets {
        getByName("main") {
            java.srcDirs("src/main/java", "src/main/kotlin")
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
    implementation(files("../libs/godot3.aar"))
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.core:core-ktx:1.15.0")
}
