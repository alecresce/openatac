plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Optional release signing: pass -Patacmerda.signing.keystore=... or set KEYSTORE_FILE /
// KEYSTORE_PASSWORD / KEY_ALIAS / KEY_PASSWORD in the environment (CI uses GitHub Secrets).
val releaseKeystorePath: String? = (project.findProperty("atacmerda.signing.keystore") as String?)
    ?: System.getenv("KEYSTORE_FILE")
val releaseKeystoreFile: File? = releaseKeystorePath?.takeIf { it.isNotBlank() }?.let { file(it) }?.takeIf { it.exists() }

android {
    namespace = "it.atacmerda.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "it.atacmerda.app"
        minSdk = 26
        targetSdk = 35
        versionCode = (project.findProperty("atacmerda.versionCode") as String?)?.toIntOrNull() ?: 1
        versionName = (project.findProperty("atacmerda.versionName") as String?) ?: "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }

        // Configurable placeholders: set these in gradle.properties (or CI -P flags).
        val githubOwner = (project.findProperty("atacmerda.github.owner") as String?) ?: "tuo-utente"
        val githubRepo = (project.findProperty("atacmerda.github.repo") as String?) ?: "atac-merda"
        val dataBaseUrl = (project.findProperty("atacmerda.data.baseUrl") as String?)
            ?: "https://$githubOwner.github.io/$githubRepo/data"
        buildConfigField("String", "GITHUB_OWNER", "\"$githubOwner\"")
        buildConfigField("String", "GITHUB_REPO", "\"$githubRepo\"")
        buildConfigField("String", "DATA_BASE_URL", "\"$dataBaseUrl\"")
    }

    signingConfigs {
        if (releaseKeystoreFile != null) {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = System.getenv("KEYSTORE_PASSWORD") ?: (project.findProperty("atacmerda.signing.storePassword") as String?)
                keyAlias = System.getenv("KEY_ALIAS") ?: (project.findProperty("atacmerda.signing.keyAlias") as String?)
                keyPassword = System.getenv("KEY_PASSWORD") ?: (project.findProperty("atacmerda.signing.keyPassword") as String?)
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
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
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")

    implementation("org.maplibre.gl:android-sdk:11.8.0")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20160810")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
