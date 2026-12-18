plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
android { namespace = "com.demo.desertmaps"; compileSdk = 35
 defaultConfig { applicationId = "com.demo.desertmaps"; minSdk = 23; targetSdk = 34; versionCode = 1; versionName = "1.0" }
 buildFeatures { compose = true }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("org.maplibre.gl:android-sdk:11.8.0"); implementation("androidx.activity:activity-compose:1.10.1"); implementation(platform("androidx.compose:compose-bom:2025.02.00")); implementation("androidx.compose.material3:material3"); implementation("androidx.compose.ui:ui") }