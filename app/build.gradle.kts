import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

fun propOrEmpty(name: String): String =
    localProps.getProperty(name, System.getenv(name) ?: "").replace("\"", "\\\"")

android {
    namespace = "com.framelock.app"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "com.framelock.app"
        minSdk = 28
        targetSdk = 37
        versionCode = 7
        versionName = "1.5.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Proxy endpoint and app token injected at build time from local.properties or env; never committed.
        buildConfigField("String", "SCRIPT_PROXY_URL", "\"${propOrEmpty("FRAMELOCK_SCRIPT_PROXY_URL")}\"")
        buildConfigField("String", "APP_TOKEN", "\"${propOrEmpty("FRAMELOCK_APP_TOKEN")}\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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



    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        noCompress += "task"
    }
}

dependencies {
    implementation(libs.exif)
    implementation(project(":core-model"))
    implementation(project(":core-continuity"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.arcore)
    implementation(libs.mediapipe.tasks.vision)
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)

    testImplementation(libs.junit4)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.test.ext)
}
