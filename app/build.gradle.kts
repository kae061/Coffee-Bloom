plugins {
    id("com.google.dagger.hilt.android")
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.kotlin.kapt")
}

// Java test-worker argument files on Windows may misread non-ASCII classpaths.
providers.gradleProperty("bloomBuildDir").orNull?.let { layout.buildDirectory.set(file(it)) }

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
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { test ->
            test.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
            providers.gradleProperty("bloomRobolectricSdk").orNull?.let { path ->
                test.systemProperty("robolectric.dependency.dir", path)
                test.systemProperty("robolectric.offline", "true")
            }
        }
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

kapt { correctErrorTypes = true; arguments { arg("room.schemaLocation", "$projectDir/schemas") } }

dependencies {
    implementation("com.google.dagger:hilt-android:2.57.2")
    kapt("com.google.dagger:hilt-compiler:2.57.2")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")
    implementation("androidx.hilt:hilt-work:1.2.0")
    kapt("androidx.hilt:hilt-compiler:1.2.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.9")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-kotlinx-serialization:2.11.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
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
    implementation("androidx.room:room-runtime:2.8.4")
    implementation("androidx.room:room-ktx:2.8.4")
    kapt("androidx.room:room-compiler:2.8.4")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
