plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "kg.coffeebloom.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "kg.coffeebloom.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        val linksHost = providers.environmentVariable("BLOOM_APP_LINKS_HOST").orNull
            ?.takeIf { it.matches(Regex("[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}")) }
        manifestPlaceholders["bloomLinksHost"] = linksHost ?: "disabled.invalid"
        manifestPlaceholders["bloomLinksEnabled"] = (linksHost != null).toString()
        if (linksHost != null) resValue("string", "bloom_links_host", linksHost)
        val firebaseResources = mapOf(
            "google_app_id" to "BLOOM_FIREBASE_APP_ID",
            "google_api_key" to "BLOOM_FIREBASE_API_KEY",
            "gcm_defaultSenderId" to "BLOOM_FIREBASE_SENDER_ID",
            "project_id" to "BLOOM_FIREBASE_PROJECT"
        ).mapValues { (_, variable) -> providers.environmentVariable(variable).orNull }
        if (firebaseResources.values.all { !it.isNullOrBlank() }) {
            firebaseResources.forEach { (name, value) -> resValue("string", name, requireNotNull(value)) }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.maplibre.gl:android-sdk:11.8.0")
    implementation(platform("com.google.firebase:firebase-bom:34.16.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-messaging")
}
