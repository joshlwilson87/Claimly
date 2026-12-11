plugins {
    id("com.android.application") version "8.7.3"
    id("org.jetbrains.kotlin.android") version "2.0.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
    id("com.google.devtools.ksp") version "2.0.21-1.0.28"
}
val distributionVersion = providers.gradleProperty("claimlyVersionCode").map { value ->
    require(value.toIntOrNull() in 2..2_100_000_000) { "claimlyVersionCode must be between 2 and 2100000000" }
    value.toInt()
}

val updateFeed = providers.environmentVariable("CLAIMLY_UPDATE_BASE_URL").orElse("").get().let { base ->
    if (base.isEmpty()) "" else {
        require(base.matches(Regex("https://[a-zA-Z0-9.-]+(?::[0-9]+)?(?:/[a-zA-Z0-9_/-]+)?/?"))) {
            "CLAIMLY_UPDATE_BASE_URL must be a credential-free HTTPS base URL"
        }
        base.trimEnd('/') + "/latest.json"
    }
}

android {
    namespace = "au.org.claimly"
    compileSdk = 35
    defaultConfig { applicationId = "au.org.claimly"; minSdk = 26; targetSdk = 35; versionCode = 1; versionName = "0.1.0"; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".prototype"
            versionNameSuffix = "-prototype"
        }
        create("distribution") {
            initWith(getByName("release"))
            applicationIdSuffix = ".prototype"
            versionNameSuffix = "-prototype"
            matchingFallbacks += "release"
        }
    }
    defaultConfig { buildConfigField("String", "CLAIMLY_UPDATE_FEED", "\"$updateFeed\"") }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    sourceSets {
        getByName("main").res.srcDir("../ui/src/main/res")
        getByName("androidTest").assets.srcDir("../documents/tests/fixtures")
    }
}
androidComponents {
    onVariants(selector().withBuildType("distribution")) { variant ->
        variant.outputs.forEach { output ->
            output.versionCode.set(distributionVersion.orElse(2))
            output.versionName.set(distributionVersion.orElse(2).map { "0.1.$it-prototype" })
        }
    }
}

kotlin {
    sourceSets {
        getByName("main").kotlin.apply {
            srcDirs("../contracts", "../core", "../data", "../export",
                "../ui/src/main/kotlin", "../documents/src/main/kotlin")
            exclude("**/tests/**", "**/*Test.kt")
        }
        getByName("androidTest").kotlin.srcDir("../documents/src/androidTest/kotlin")
        getByName("debug").kotlin.srcDir("../ui/src/debug/kotlin")
    }
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
