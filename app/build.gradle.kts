import java.net.URI
import java.util.zip.ZipFile

plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
android { namespace = "com.demo.desertmaps"; compileSdk = 35
 defaultConfig { applicationId = "com.demo.desertmaps"; minSdk = 23; targetSdk = 34; versionCode = 1; versionName = "1.0" }
 buildFeatures { compose = true }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("org.maplibre.gl:android-sdk:11.8.0"); implementation("androidx.activity:activity-compose:1.10.1"); implementation(platform("androidx.compose:compose-bom:2025.02.00")); implementation("androidx.compose.material3:material3"); implementation("androidx.compose.ui:ui") }

// Supply -PgeoNamesZip=/path/to/SA.zip for repeatable or offline builds.
val saSource = providers.gradleProperty("geoNamesZip").orNull
val geoAssets = layout.buildDirectory.dir("generated/geoNames")
android.sourceSets["main"].assets.srcDir(geoAssets)
val prepareSaudiPlaces = tasks.register("prepareSaudiPlaces") {
    val target = geoAssets.get().file("SA.txt").asFile
    val local = saSource?.let { rootProject.file(it) }
    if (local != null) inputs.file(local)
    inputs.property("source", saSource ?: "GeoNames daily")
    outputs.file(target)
    doLast {
        val archive = local ?: temporaryDir.resolve("SA.zip").also { zip ->
            val connection = URI("https://download.geonames.org/export/dump/SA.zip").toURL().openConnection()
            connection.connectTimeout = 20000
            connection.readTimeout = 60000
            connection.getInputStream().use { src -> zip.outputStream().use { src.copyTo(it) } }
        }
        ZipFile(archive).use { zip ->
            val entry = requireNotNull(zip.getEntry("SA.txt"))
            require(entry.size in 100000L..50000000L)
            target.parentFile.mkdirs()
            zip.getInputStream(entry).use { src -> target.outputStream().use { src.copyTo(it) } }
        }
    }
}
tasks.named("preBuild").configure { dependsOn(prepareSaudiPlaces) }
