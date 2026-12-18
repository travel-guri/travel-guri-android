import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val apiUrl = providers.gradleProperty("travelGuriApiUrl").orElse("https://3.36.70.188").get().trimEnd('/')
require(apiUrl.isEmpty() || apiUrl.matches(Regex("""https://[A-Za-z0-9.:-]+|http://(10\.0\.2\.2|127\.0\.0\.1|localhost):[0-9]+"""))) {
    "Set travelGuriApiUrl to an HTTPS origin or a local development origin."
}

val localProperties = rootProject.file("local.properties")
val routeOnly = providers.gradleProperty("routeOnly").orNull == "true"
val kakaoNativeAppKey = if (!routeOnly && localProperties.isFile) {
    localProperties.inputStream().use { input ->
        Properties().apply { load(input) }.getProperty("KAKAO_NATIVE_APP_KEY", "").trim()
    }
} else ""
require(kakaoNativeAppKey.matches(Regex("[A-Za-z0-9]*"))) {
    "KAKAO_NATIVE_APP_KEY must contain only letters and digits."
}

android {
    namespace = "com.triprecap.mockup"
    compileSdk = 35
    if (routeOnly) {
        packaging.jniLibs.excludes.add("**/libK3fAndroid.so")
    }
    useLibrary("android.car", false)

    defaultConfig {
        applicationId = "com.triprecap.mockup"
        // Pleos Connect 앱 요구사항: minSdk 28 이상
        minSdk = 28
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-mockup"
        buildConfigField("String", "TRAVEL_GURI_API_URL", "\"$apiUrl\"")
        buildConfigField("String", "KAKAO_NATIVE_APP_KEY", "\"$kakaoNativeAppKey\"")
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
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.kakao.maps.open:android:2.15.2")
    implementation(libs.vehicle.sdk)
    implementation("ai.pleos.playground:NaviHelper:3.0.5")
    implementation(libs.fused.location.sdk)
    implementation(libs.kotlin.reflect)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.material3)
}
