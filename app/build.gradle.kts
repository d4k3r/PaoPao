plugins {
    id("com.android.application")
}

android {
    namespace = "io.github.d4k3r.paopao"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.d4k3r.paopao"
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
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
