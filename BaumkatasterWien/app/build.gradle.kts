import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

val localTests = providers.environmentVariable("TEST_LOCAL_REGISTRY").orNull == "true"
val debugUrl = if (localTests || providers.gradleProperty("registryLocal").orNull == "true") {
    "http://127.0.0.1:8080/api/v1/"
} else {
    "https://android.rueckgr.at/baumkataster/api/v1/"
}

val releaseUrl = providers.gradleProperty("registryReleaseUrl").orNull.orEmpty()
val validReleaseUrl = runCatching {
    val url = URI(releaseUrl)
    val host = url.host.orEmpty().lowercase()
    url.scheme == "https" && url.userInfo == null && url.query == null && url.fragment == null &&
        url.rawPath in setOf("/api/v1/", "/baumkataster/api/v1/") && (url.port == -1 || url.port in 1..65535) &&
        '.' in host && host.substringAfterLast('.').any { it.isLetter() } &&
        !host.startsWith("[") && !host.endsWith(".localhost") && !host.endsWith(".local")
}.getOrDefault(false)

android {
    namespace = "at.rueckgr.android.baumkatasterwien"
    compileSdk = 36

    defaultConfig {
        applicationId = "at.rueckgr.android.baumkatasterwien"
        minSdk = 23
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            buildConfigField("String", "API_URL", "\"$debugUrl\"")
        }
        release {
            buildConfigField("String", "API_URL", "\"${if (validReleaseUrl) releaseUrl else ""}\"")
        }
    }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all { test ->
            if (localTests) {
                test.outputs.upToDateWhen { false }
            } else {
                test.exclude("**/LocalActivityTest.class", "**/LocalRegistryTest.class")
            }
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
}

val checkReleaseUrl = tasks.register("checkReleaseUrl") {
    val valid = validReleaseUrl
    doLast {
        require(valid) { "Set -PregistryReleaseUrl=https://your-api-host/api/v1/ for release builds" }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(checkReleaseUrl) }

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.compose.material3:material3")
    implementation("org.maplibre.gl:android-sdk:12.3.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-kotlinx-serialization:2.11.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}
