import java.util.Properties

plugins {
    alias(libs.plugins.android.library)
}

// Секреты ntfy (URL/топик/токен) НЕ хардкодятся в исходниках. Значения читаются из
// -P<NAME>=... или из локального local.properties (в .gitignore). Значения по умолчанию
// безопасны: пустые URL/топик и минимальный уровень WARN.
val ntfyProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

fun ntfyProperty(name: String, default: String): String =
    providers.gradleProperty(name).orNull
        ?: ntfyProperties.getProperty(name)
        ?: default

android {
    namespace = "org.olcbox.app.ntfy"
    compileSdk = 37

    defaultConfig {
        minSdk = 23

        buildConfigField("String", "NTFY_BASE_URL", "\"${ntfyProperty("NTFY_BASE_URL", "")}\"")
        buildConfigField("String", "NTFY_TOPIC", "\"${ntfyProperty("NTFY_TOPIC", "")}\"")
        buildConfigField("String", "NTFY_BEARER_TOKEN", "\"${ntfyProperty("NTFY_BEARER_TOKEN", "")}\"")
        buildConfigField("int", "NTFY_MIN_PRIORITY", ntfyProperty("NTFY_MIN_PRIORITY", "4"))
        buildConfigField("boolean", "NTFY_ALLOW_PII", ntfyProperty("NTFY_ALLOW_PII", "false"))
        buildConfigField("boolean", "NTFY_SANITIZE_ENABLED", ntfyProperty("NTFY_SANITIZE_ENABLED", "true"))
        buildConfigField("boolean", "NTFY_AUTO_SEND_ENABLED", ntfyProperty("NTFY_AUTO_SEND_ENABLED", "true"))
    }

    buildFeatures {
        buildConfig = true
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
}

dependencies {
    implementation(libs.kotlinx.coroutines.android)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("com.jakewharton.timber:timber:5.0.1")
    implementation("androidx.annotation:annotation:1.9.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation(libs.kotlinx.coroutines.test)
}
