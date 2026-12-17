plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    // This check misreads produceState blocks that do set `value` (false alarms on the newer Kotlin compiler).
    lint { disable += "ProduceStateDoesNotAssignValue" }
    namespace = "com.cantus.player"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.cantus.player"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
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
    // New Cantus code lives in src/main/kotlin. The old src/main/java folder is ignored
    // (delete it by hand when you like).
    sourceSets.getByName("main") {
        java.setSrcDirs(listOf("src/main/kotlin"))
        kotlin.setSrcDirs(listOf("src/main/kotlin"))
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    testImplementation(libs.junit)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.guava)
    // TagLib: reads and writes the tags inside music files (title, artist, ISRC, lyrics...).
    implementation(libs.kyant.taglib)

    implementation(libs.coil.compose)
    // Palette: picks colours from album art for the Now Playing background.
    implementation(libs.androidx.palette)
    // WorkManager: song info is looked up in the background (only while songs are waiting), and stops when done.
    implementation(libs.androidx.work)
}
