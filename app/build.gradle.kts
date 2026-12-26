plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Phone ABIs by default. CI passes -PplyraAbis=x86_64 to build the same release config for an emulator.
val plyraAbis = (project.findProperty("plyraAbis") as String? ?: "arm64-v8a,armeabi-v7a").split(",")
// Release signing comes from the environment so no key is ever committed.
val keystorePath: String? = System.getenv("PLYRA_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }

android {
    namespace = "com.simbuild.plyra"
    compileSdk = 35
    // Point AGP at an installed NDK (CI provides one) so native libraries get their debug symbols stripped.
    System.getenv("ANDROID_NDK_HOME")?.let { home ->
        ndkPath = home
        // AGP only uses the NDK at ndkPath when ndkVersion matches it.
        file("$home/source.properties").takeIf { it.exists() }?.readLines()
            ?.firstOrNull { it.startsWith("Pkg.Revision") }
            ?.let { ndkVersion = it.substringAfter('=').trim() }
    }
    defaultConfig {
        applicationId = "com.simbuild.plyra"
        minSdk = 23
        targetSdk = 35
        versionCode = 10
        versionName = "1.0.4"
        resourceConfigurations += listOf("en")
    }
    buildFeatures { viewBinding = true }
    signingConfigs {
        if (keystorePath != null) create("release") {
            storeFile = file(keystorePath)
            storePassword = System.getenv("PLYRA_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("PLYRA_KEY_ALIAS")
            keyPassword = System.getenv("PLYRA_KEY_PASSWORD")
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            // Without a configured key the APK is debug-signed: installable, but not upgradeable across builds.
            signingConfig = signingConfigs.getByName(if (keystorePath != null) "release" else "debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    splits {
        abi {
            isEnable = true
            reset()
            include(*plyraAbis.toTypedArray())
            isUniversalApk = false
        }
    }
    packaging {
        // Compress native libraries inside the APK (smaller download; Android extracts them at install).
        jniLibs { useLegacyPackaging = true }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("org.videolan.android:libvlc-all:3.6.5")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("com.google.android.gms:play-services-cast-framework:21.5.0")
    implementation("androidx.mediarouter:mediarouter:1.7.0")
}
