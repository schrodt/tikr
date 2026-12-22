plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// Version kommt beim automatischen Release aus dem Git-Tag (-PappVersion=0.2.0), sonst gilt der Standard.
val appVersion = (findProperty("appVersion") as String?)?.removePrefix("v")?.takeIf { it.isNotBlank() } ?: "0.1.0"

/**
 * Versionscode, muss bei jedem Release steigen (Google Play lehnt gleiche Codes ab):
 * 1.2.3 → 1020399; Vorabversionen liegen davor: 1.2.3-alpha2 → 1020312, -beta1 → 1020331, -rc2 → 1020352.
 */
fun versionCodeOf(version: String): Int {
    val parts = version.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 } + listOf(0, 0, 0)
    val pre = version.substringAfter('-', "").lowercase()
    val stage = when {
        pre.isEmpty() -> 99
        else -> {
            val n = Regex("\\d+").find(pre)?.value?.toIntOrNull()?.coerceIn(0, 9) ?: 0
            when {
                pre.startsWith("rc") -> 50
                pre.startsWith("beta") -> 30
                else -> 10
            } + n
        }
    }
    return parts[0] * 1_000_000 + parts[1] * 10_000 + parts[2] * 100 + stage
}

// Eigener Signaturschlüssel (für Updates nötig): Pfad und Passwörter als Umgebungsvariablen oder
// Gradle-Properties. Ohne Angaben wird mit dem Debug-Schlüssel signiert.
fun setting(name: String): String? =
    (findProperty(name) as String?)?.takeIf { it.isNotBlank() } ?: System.getenv(name)?.takeIf { it.isNotBlank() }
val keystoreFile = setting("TIKR_KEYSTORE_FILE")?.let { file(it) }?.takeIf { it.exists() }

android {
    namespace = "app.tikr"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "app.tikr"
        minSdk = 26
        targetSdk = 36
        versionCode = versionCodeOf(appVersion).coerceAtLeast(3)
        versionName = appVersion
    }

    // Vertriebswege mit derselben Paket-ID: „foss“ für GitHub und F-Droid (alles frei, Unterstützen-Links),
    // „play“ für Google Play (ohne Links zu anderen Bezahlwegen, Google-Play-Richtlinie).
    flavorDimensions += "distribution"
    productFlavors {
        create("foss") {
            dimension = "distribution"
            isDefault = true
            buildConfigField("String", "DISTRIBUTION", "\"foss\"")
            buildConfigField("boolean", "SUPPORT_LINKS", "true")
            buildConfigField("boolean", "UPDATE_CHECK", "true")
        }
        create("play") {
            dimension = "distribution"
            buildConfigField("String", "DISTRIBUTION", "\"play\"")
            buildConfigField("boolean", "SUPPORT_LINKS", "false")
            buildConfigField("boolean", "UPDATE_CHECK", "false")
        }
    }

    signingConfigs {
        if (keystoreFile != null) {
            create("release") {
                storeFile = keystoreFile
                storePassword = setting("TIKR_KEYSTORE_PASSWORD")
                keyAlias = setting("TIKR_KEY_ALIAS")
                keyPassword = setting("TIKR_KEY_PASSWORD") ?: setting("TIKR_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    sourceSets {
        // Exportierte Room-Schemas für Migrationstests
        // (Robolectric liest Assets aus dem Debug-Build; im Release sind sie nicht enthalten.)
        getByName("debug").assets.directories.add("$projectDir/schemas")
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Optional anderer Maven-Spiegel für Robolectric (z. B. hinter einem Firmen-Proxy).
            (project.findProperty("robolectricRepoUrl") as String?)?.let { url ->
                it.systemProperty("robolectric.dependency.repo.url", url)
            }
            it.maxHeapSize = "2g"
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.androidx.room.testing)
}
