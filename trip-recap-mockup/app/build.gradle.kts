plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val apiUrl = providers.gradleProperty("travelGuriApiUrl").orElse("").get().trimEnd('/')
require(apiUrl.isEmpty() || apiUrl.matches(Regex("""https://[A-Za-z0-9.:-]+|http://(10\.0\.2\.2|127\.0\.0\.1|localhost):[0-9]+"""))) {
    "Set travelGuriApiUrl to an HTTPS origin or a local development origin."
}

android {
    namespace = "com.triprecap.mockup"
    compileSdk = 35
    useLibrary("android.car", false)

    defaultConfig {
        applicationId = "com.triprecap.mockup"
        // Pleos Connect 앱 요구사항: minSdk 28 이상
        minSdk = 28
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-mockup"
        buildConfigField("String", "TRAVEL_GURI_API_URL", "\"$apiUrl\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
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
    implementation(libs.vehicle.sdk)
    implementation(libs.fused.location.sdk)
    implementation(libs.kotlin.reflect)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.material3)
}
