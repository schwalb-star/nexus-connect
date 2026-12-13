import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val nexusBaseUrl = providers.gradleProperty("nexusBaseUrl")
    .orElse("")
    .get()
    .trim()
    .trimEnd('/')

if (nexusBaseUrl.isNotEmpty()) {
    val parsedUrl = URI(nexusBaseUrl)
    require(
        parsedUrl.scheme.equals("https", ignoreCase = true) &&
        parsedUrl.host != null &&
        parsedUrl.userInfo == null &&
        parsedUrl.query == null &&
        parsedUrl.fragment == null &&
        (parsedUrl.path.isNullOrEmpty() || parsedUrl.path == "/")
    ) {
        "nexusBaseUrl muss eine gültige HTTPS-Adresse ohne Zugangsdaten, Pfad oder Query sein."
    }
}

android {
    namespace = "de.nexusconnect.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "de.nexusconnect.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        buildConfigField(
            "String",
            "NEXUS_BASE_URL",
            "\"$nexusBaseUrl\""
        )
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.10.1")

    implementation(platform("androidx.compose:compose-bom:2025.10.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
