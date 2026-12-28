plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.compose)
    alias(libs.plugins.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "dev.rez.screenshift"
    compileSdk = 37
    defaultConfig {
        applicationId = "dev.rez.screenshift"
        minSdk = 30
        targetSdk = 37
        versionCode = 14
        versionName = "1.0.2"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    buildTypes {
        create("personal") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            // Retain the phone-tested installation's identity for local updates.
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.room)
    ksp(libs.compiler)
    implementation(libs.navigation)
    implementation(platform(libs.compose.bom))
    implementation(libs.material3)
    implementation(libs.icons)
    implementation(libs.activity)
    implementation(libs.lifecycle.compose)
    implementation(libs.lifecycle.vm)
    implementation(libs.datastore)
    implementation(libs.serialization)
    implementation(libs.coil)
    testImplementation(libs.junit)
}
