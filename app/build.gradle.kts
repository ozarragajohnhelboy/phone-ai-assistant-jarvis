import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// The sherpa-onnx AAR is optional at build time. Drop it into app/libs/ (see README)
// and the real wake-word engine is compiled in. Without it the app still builds and
// falls back to a debug energy trigger so the foreground-service spike can be tested.
val sherpaAar: File? = file("libs").listFiles { f -> f.name.startsWith("sherpa-onnx") && f.extension == "aar" }?.firstOrNull()

fun loadOpenAiKey(): String {
    val fromFile = rootProject.file("secrets.properties").takeIf { it.exists() }?.let { file ->
        val props = Properties()
        file.inputStream().use { props.load(it) }
        props.getProperty("OPENAI_API_KEY")?.trim().orEmpty()
    }.orEmpty()
    if (fromFile.isNotEmpty()) return fromFile
    return System.getenv("OPENAI_API_KEY")?.trim().orEmpty()
}

fun asJavaStringLiteral(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

val embeddedOpenAiKey = loadOpenAiKey()

android {
    namespace = "com.jarvis.assistant"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.jarvis.assistant"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.2.0"
        ndk {
            abiFilters += "arm64-v8a"
        }
        buildConfigField("String", "OPENAI_API_KEY", asJavaStringLiteral(embeddedOpenAiKey))
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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

    sourceSets {
        if (sherpaAar != null) {
            getByName("main").java.srcDir("src/sherpa/kotlin")
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.androidx.security.crypto)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    if (sherpaAar != null) {
        implementation(files(sherpaAar))
    }
}
