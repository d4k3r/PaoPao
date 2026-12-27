import java.util.Properties

plugins {
    id("com.android.application")
}

// The key is not in the repository. Without it a release build is signed with the debug key.
val signingFile = rootProject.file("signing/signing.properties")

android {
    namespace = "io.github.d4k3r.paopao"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.d4k3r.paopao"
        minSdk = 30
        targetSdk = 36
        versionCode = 2
        versionName = "1.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Lets the player choose the language of the game alone in the system settings.
    androidResources {
        generateLocaleConfig = true
    }

    signingConfigs {
        if (signingFile.exists()) {
            val signing = Properties().apply { signingFile.inputStream().use(::load) }
            create("release") {
                storeFile = signingFile.resolveSibling(signing.getProperty("store"))
                storePassword = signing.getProperty("password")
                keyAlias = signing.getProperty("alias")
                keyPassword = signing.getProperty("password")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    // Generated from the original game by tools/extract_assets.py, never committed.
    sourceSets["main"].res.srcDir("original/res")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

val checkOriginalAssets = tasks.register("checkOriginalAssets") {
    val sprites = file("original/res/drawable-nodpi/sprites.webp")
    doLast {
        if (!sprites.exists()) throw GradleException(
            "The original artwork is missing. Run: python3 tools/extract_assets.py path/to/PAOPAO.EXE",
        )
    }
}
tasks.named("preBuild") { dependsOn(checkOriginalAssets) }

dependencies {
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.7.0")
}
