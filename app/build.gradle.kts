import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}
android {
    namespace = "no.vardir.spor"
    compileSdk = 35
    defaultConfig {
        applicationId = "no.vardir.spor"
        minSdk = 28
        targetSdk = 35
        val ciBuild = providers.environmentVariable("SPOR_CI_BUILD_NUMBER").orNull?.toInt()
        versionCode = ciBuild ?: 4
        versionName = ciBuild?.let { "0.1.3-dev.$it" } ?: "0.1.3-dev"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    // Public debug-only key, committed so every CI runner signs with the same certificate and each
    // spor-debug APK installs as an update of the last. Never use it for release signing.
    val stableDebugKeystore = layout.buildDirectory.file("signing/spor-debug.p12")
    val prepareDebugKeystore = tasks.register("prepareDebugKeystore") {
        val encoded = layout.projectDirectory.file("debug-keystore.b64")
        inputs.file(encoded)
        outputs.file(stableDebugKeystore)
        doLast {
            val output = stableDebugKeystore.get().asFile
            output.parentFile.mkdirs()
            output.writeBytes(Base64.getMimeDecoder().decode(encoded.asFile.readText()))
        }
    }
    signingConfigs {
        getByName("debug") {
            storeFile = stableDebugKeystore.get().asFile
            storeType = "pkcs12"
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    tasks.matching { it.name.startsWith("validateSigning") }.configureEach { dependsOn(prepareDebugKeystore) }
    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.room:room-runtime:2.7.0")
    implementation("androidx.room:room-ktx:2.7.0")
    ksp("androidx.room:room-compiler:2.7.0")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    testImplementation("junit:junit:4.13.2")
    // Android's org.json is a stub in local unit tests.
    testImplementation("org.json:json:20240303")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.room:room-testing:2.7.0")
}
