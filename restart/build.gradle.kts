import com.android.build.api.artifact.SingleArtifact

plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.garulf.overwatch.restart"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        minSdk = 31
        targetSdk = 35
        versionCode = 1
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions.unitTests.isIncludeAndroidResources = true
}

androidComponents.onVariants { variant ->
    configurations.consumable("${variant.name}RestartApk") {
        outgoing.artifact(variant.artifacts.get(SingleArtifact.APK))
    }
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
