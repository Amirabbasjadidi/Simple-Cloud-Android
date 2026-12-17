import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// Release signing comes from keystore.properties (git-ignored, see README): storeFile/… for the normal
// app, admin.storeFile/… for the admin app (its own key). Without them that release build is unsigned.
val keystoreProps = rootProject.file("keystore.properties").takeIf { it.exists() }
    ?.let { file -> Properties().apply { file.inputStream().use(::load) } }

android {
    namespace = "io.github.amirabbasjadidi.simplecloud"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.amirabbasjadidi.simplecloud"
        minSdk = 26
        targetSdk = 37
        // The release workflow passes both from the git tag (v1.4.2 → 1.4.2 / 10402); local builds use these.
        versionCode = providers.gradleProperty("versionCode").orNull?.toInt() ?: 10325
        versionName = providers.gradleProperty("versionName").orNull ?: "1.3.25"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystoreProps != null) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
            if (keystoreProps.getProperty("admin.storeFile") != null) {
                create("adminRelease") {
                    storeFile = rootProject.file(keystoreProps.getProperty("admin.storeFile"))
                    storePassword = keystoreProps.getProperty("admin.storePassword")
                    keyAlias = keystoreProps.getProperty("admin.keyAlias")
                    keyPassword = keystoreProps.getProperty("admin.keyPassword")
                }
            }
        }
    }

    // Two apps from one code base (server docs/api.md §9). Shared code lives in src/main; the admin app's
    // own screens in src/admin. The release key is per flavor (a build type's key would win over it).
    flavorDimensions += "app"
    productFlavors {
        create("user") {
            dimension = "app"
            buildConfigField("boolean", "ADMIN", "false")
        }
        create("admin") {
            dimension = "app"
            applicationId = "io.github.amirabbasjadidi.simplecloud.admin"
            buildConfigField("boolean", "ADMIN", "true")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    productFlavors.getByName("user").signingConfig = signingConfigs.findByName("release")
    productFlavors.getByName("admin").signingConfig = signingConfigs.findByName("adminRelease")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.zxing.cpp)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.work.runtime)
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    implementation(libs.media3.exoplayer) // approved for video/audio preview
    implementation(libs.media3.ui)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.mockwebserver)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.test.ext.junit)
}
