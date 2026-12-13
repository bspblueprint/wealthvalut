// "java" inside android { } means Gradle's Java settings, so the keystore class is imported here
import java.security.KeyStore

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

android {
    namespace = "com.wealthvault.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.wealthvault.app"
        minSdk = 26
        targetSdk = 35
        // Each GitHub build gets a higher version code, so Android treats it as an update
        // (and Settings › App updates can tell a newer build from the one on the phone).
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = "1.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // A fixed signing key lets new builds install over old ones without losing data.
    // CI provides it through environment variables (see .github/workflows/build.yml).
    val keystorePath = System.getenv("KEYSTORE_PATH")
    val storePass = System.getenv("KEYSTORE_PASSWORD").orEmpty()
    // KEY_ALIAS / KEY_PASSWORD may be left unset: the keystore's (only) key is used, with the keystore password
    val alias = System.getenv("KEY_ALIAS")?.takeIf { it.isNotBlank() } ?: keystorePath?.let { path ->
        runCatching {
            val ks = KeyStore.getInstance(KeyStore.getDefaultType())  // PKCS12; also reads JKS
            file(path).inputStream().use { input -> ks.load(input, storePass.toCharArray()) }
            ks.aliases().toList().firstOrNull { name -> ks.isKeyEntry(name) }
        }.getOrNull()
    }
    // A key that is set but can't be opened stops the build, so a build is never quietly left
    // unsigned or signed with another key (which couldn't install over the app on the phone).
    if (keystorePath != null && alias == null) {
        throw GradleException(
            if (storePass.isEmpty()) "KEYSTORE_BASE64 is set but KEYSTORE_PASSWORD is empty"
            else "The key in KEYSTORE_BASE64 doesn't open with KEYSTORE_PASSWORD (or holds no key)",
        )
    }
    val appSigning = if (keystorePath != null && file(keystorePath).exists() && alias != null) {
        println("Signing with key alias '" + alias + "'")
        signingConfigs.create("app") {
            storeFile = file(keystorePath)
            storePassword = storePass
            keyAlias = alias
            keyPassword = System.getenv("KEY_PASSWORD")?.takeIf { it.isNotBlank() } ?: storePass
        }
    } else {
        if (keystorePath != null) println("WARNING: couldn't open the keystore (check KEYSTORE_PASSWORD); building unsigned")
        null
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (appSigning != null) signingConfig = appSigning
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            if (appSigning != null) signingConfig = appSigning
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

// Room's Gradle plugin exports the schema per variant, avoiding the debug/release race
// on a shared schema file ("Empty schema file").
room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    implementation(libs.datastore.preferences)
    implementation(libs.biometric)
    implementation(libs.androidx.work.runtime.ktx)


    implementation(libs.coroutines.android)
    implementation(libs.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)

    testImplementation(libs.junit)
}
