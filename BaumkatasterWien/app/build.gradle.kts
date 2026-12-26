import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

// Keep untagged development builds independent of Git history and CI run numbers.
val appVersion = providers.gradleProperty("registryReleaseTag").getOrElse("android-v1.0.0").let { tag ->
    val match = Regex("""android-v(0|[1-9][0-9]{0,3})\.(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,2})""")
        .matchEntire(tag) ?: error("Expected android-vMAJOR.MINOR.PATCH with minor and patch below 1000")
    val (major, minor, patch) = match.groupValues.drop(1).map(String::toLong)
    val code = major * 1_000_000 + minor * 1_000 + patch
    require(code in 1..2_100_000_000L) { "Android version code outside Google Play limits" }
    tag.removePrefix("android-v") to code.toInt()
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
        applicationId = "at.rueckgr.android.baumkataster"
        minSdk = 23
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = appVersion.second
        versionName = appVersion.first
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            buildConfigField("String", "API_URL", "\"$debugUrl\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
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

// AGP 9.5.3 still reads this directory when API 23 CI disables device file collection.
if (providers.gradleProperty("android.enableAdditionalTestOutput").orNull == "false") {
    tasks.matching { it.name == "connectedDebugAndroidTest" }.configureEach {
        val outputDir = property("additionalTestOutputDir") as DirectoryProperty
        outputDir.convention(layout.buildDirectory.dir("outputs/additionalTestOutput/$name"))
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
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-kotlinx-serialization:2.11.0")

    androidTestImplementation(platform("androidx.compose:compose-bom:2025.10.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.6.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}
