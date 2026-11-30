import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.kapt")
}
if (file("google-services.json").isFile) {
    apply(plugin = "com.google.gms.google-services")
}
val secrets = Properties()
rootProject.file("secrets.properties").takeIf { it.isFile }?.inputStream()?.use { secrets.load(it) }

val emulatorHost = secrets.getProperty("FIREBASE_EMULATOR_HOST", "").trim()
require(emulatorHost.matches(Regex("[A-Za-z0-9.-]*"))) {
    "FIREBASE_EMULATOR_HOST debe ser un nombre o una dirección IPv4 sin puerto."
}

android {
    namespace = "mx.edu.itvo.alertavecinal"
    compileSdk = 35
    defaultConfig {
        applicationId = "mx.edu.itvo.alertavecinal"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
        manifestPlaceholders["MAPS_API_KEY"] = secrets.getProperty("MAPS_API_KEY", "")
        buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"$emulatorHost\"")
        buildConfigField("boolean", "MAPS_ENABLED", secrets.getProperty("MAPS_API_KEY", "").isNotBlank().toString())
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.02.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("io.insert-koin:koin-androidx-compose:4.0.2")
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    kapt("androidx.room:room-compiler:2.7.2")
    implementation("androidx.datastore:datastore-preferences:1.1.3")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation(platform("com.google.firebase:firebase-bom:33.10.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-storage")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("com.google.maps.android:maps-compose:6.4.1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
