plugins {
    id("com.android.application")
}

android {
    namespace = "com.plainplayer.app"
    compileSdk = 36
    buildToolsVersion = "36.1.0"

    defaultConfig {
        applicationId = "com.plainplayer.app"
        minSdk = 23
        targetSdk = 36
        versionCode = 51
        versionName = "3.5.1-download.preview1"
    }

    val releaseSigningEnv = listOf(
        "PLAINPLAYER_KEYSTORE_FILE", "PLAINPLAYER_KEYSTORE_PASSWORD",
        "PLAINPLAYER_KEY_ALIAS", "PLAINPLAYER_KEY_PASSWORD"
    ).associateWith { System.getenv(it)?.takeIf(String::isNotBlank) }
    val releaseSigningConfigured = releaseSigningEnv.values.all { it != null }
    check(releaseSigningConfigured || releaseSigningEnv.values.all { it == null }) {
        "Configure all four PlainPlayer signing variables or none."
    }

    if (releaseSigningConfigured) {
        signingConfigs.create("plainPlayerRelease") {
            storeFile = file(releaseSigningEnv.getValue("PLAINPLAYER_KEYSTORE_FILE")!!)
            storePassword = releaseSigningEnv.getValue("PLAINPLAYER_KEYSTORE_PASSWORD")!!
            keyAlias = releaseSigningEnv.getValue("PLAINPLAYER_KEY_ALIAS")!!
            keyPassword = releaseSigningEnv.getValue("PLAINPLAYER_KEY_PASSWORD")!!
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (releaseSigningConfigured) signingConfig = signingConfigs.getByName("plainPlayerRelease")
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    packaging {
        resources.excludes += setOf(
            "commonMain/**",
            "nonJvmMain/**",
            "META-INF/kotlin-project-structure-metadata.json"
        )
    }

}

dependencies {
    implementation(project(":tubehaus-native"))
    implementation("org.jsoup:jsoup:1.21.2")
    val media3Version = "1.11.0"
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-session:$media3Version")
    implementation("androidx.media3:media3-ui:$media3Version")
    implementation("androidx.media3:media3-cast:$media3Version") {
        // PlainPlayer uses the Views route button, so the optional Compose UI is unnecessary.
        exclude(group = "androidx.compose.material3", module = "material3")
    }
    implementation("com.google.zxing:core:3.5.3")
    // An official API-21-compatible tunnel build from before the Android 7 minimum increase.
    implementation("com.wireguard.android:tunnel:1.0.20250531")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.robolectric:robolectric:4.16.1")
}

tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    maxHeapSize = "2g"
    // Honor an explicitly configured build-network proxy in Robolectric's SDK resolver.
    listOf("https.proxyHost", "https.proxyPort", "http.proxyHost", "http.proxyPort",
            "javax.net.ssl.trustStore", "javax.net.ssl.trustStorePassword",
            "robolectric.dependency.repo.url", "plainplayer.screenshot.dir",
            "plainplayer.home.qa.data").forEach { name ->
        System.getProperty(name)?.let { systemProperty(name, it) }
    }
}
