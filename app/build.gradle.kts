import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { input ->
            load(input)
        }
    }
}

fun localProperty(name: String): String {
    return localProperties.getProperty(name).orEmpty()
}

fun buildConfigString(name: String): String {
    val value = localProperty(name)
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
    return "\"$value\""
}

fun buildConfigBoolean(name: String): String {
    return localProperty(name).equals("true", ignoreCase = true).toString()
}

android {
    namespace = "com.example.myapplication"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.example.myapplication"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            buildConfigField("String", "AI_API_URL", buildConfigString("ai.api.url"))
            buildConfigField("String", "AI_API_KEY", buildConfigString("ai.api.key"))
            buildConfigField("String", "AI_API_MODEL", buildConfigString("ai.api.model"))
            buildConfigField("boolean", "AI_API_STREAMING", buildConfigBoolean("ai.api.streaming"))
            buildConfigField("String", "AI_IMAGE_API_URL", buildConfigString("ai.image.api.url"))
            buildConfigField("String", "AI_IMAGE_API_KEY", buildConfigString("ai.image.api.key"))
            buildConfigField("String", "AI_IMAGE_API_MODEL", buildConfigString("ai.image.api.model"))
            buildConfigField("String", "WEB_SEARCH_API_URL", buildConfigString("web.search.api.url"))
            buildConfigField("String", "WEB_SEARCH_API_KEY", buildConfigString("web.search.api.key"))
            buildConfigField("String", "SPEECH_ASR_SUBMIT_URL", buildConfigString("speech.asr.submit.url"))
            buildConfigField("String", "SPEECH_ASR_QUERY_URL", buildConfigString("speech.asr.query.url"))
            buildConfigField("String", "SPEECH_ASR_APP_KEY", buildConfigString("speech.asr.app.key"))
            buildConfigField("String", "SPEECH_ASR_ACCESS_KEY", buildConfigString("speech.asr.access.key"))
            buildConfigField("String", "SPEECH_ASR_RESOURCE_ID", buildConfigString("speech.asr.resource.id"))
            buildConfigField("String", "SPEECH_ASR_UID", buildConfigString("speech.asr.uid"))
        }
        release {
            isMinifyEnabled = false
            buildConfigField("String", "AI_API_URL", buildConfigString("ai.api.url"))
            buildConfigField("String", "AI_API_KEY", buildConfigString("ai.api.key"))
            buildConfigField("String", "AI_API_MODEL", buildConfigString("ai.api.model"))
            buildConfigField("boolean", "AI_API_STREAMING", buildConfigBoolean("ai.api.streaming"))
            buildConfigField("String", "AI_IMAGE_API_URL", buildConfigString("ai.image.api.url"))
            buildConfigField("String", "AI_IMAGE_API_KEY", buildConfigString("ai.image.api.key"))
            buildConfigField("String", "AI_IMAGE_API_MODEL", buildConfigString("ai.image.api.model"))
            buildConfigField("String", "WEB_SEARCH_API_URL", buildConfigString("web.search.api.url"))
            buildConfigField("String", "WEB_SEARCH_API_KEY", buildConfigString("web.search.api.key"))
            buildConfigField("String", "SPEECH_ASR_SUBMIT_URL", buildConfigString("speech.asr.submit.url"))
            buildConfigField("String", "SPEECH_ASR_QUERY_URL", buildConfigString("speech.asr.query.url"))
            buildConfigField("String", "SPEECH_ASR_APP_KEY", buildConfigString("speech.asr.app.key"))
            buildConfigField("String", "SPEECH_ASR_ACCESS_KEY", buildConfigString("speech.asr.access.key"))
            buildConfigField("String", "SPEECH_ASR_RESOURCE_ID", buildConfigString("speech.asr.resource.id"))
            buildConfigField("String", "SPEECH_ASR_UID", buildConfigString("speech.asr.uid"))
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.activity)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.material)
    implementation(libs.okhttp)
    implementation(libs.tensorflow.lite)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
