plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.baselineprofile)
}

val previewNumber: Int? = providers.gradleProperty("previewNumber").map(String::toInt).orNull

// The TVs only install a higher versionCode. Stable a.b.c gets (a*10000 + b*100 + c)*1000;
// preview N of a.b.c sits just below it and above every earlier stable version.
fun versionCodeOf(version: String, preview: Int?): Int {
    val (major, minor, patch) = version.split('.').map(String::toInt)
    require(minor < 100 && patch < 100) { "versionCode has room for minor and patch up to 99, not $version" }
    val stable = (major * 10_000 + minor * 100 + patch) * 1_000
    if (preview == null) return stable
    require(preview in 1..999) { "preview number $preview is outside 1..999" }
    return stable - 1_000 + preview
}

android {
    namespace = "com.garulf.overwatch"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.garulf.overwatch"
        minSdk = 31
        targetSdk = 35
        versionName = "0.22.0" // x-release-please-version
        versionCode = versionCodeOf(versionName!!, previewNumber)
        previewNumber?.let { versionNameSuffix = "-rc.$it" }
        buildConfigField("String", "UPDATE_REPO", "\"Garulf/overwatch\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += listOf("armeabi-v7a", "arm64-v8a")
        }
    }

    buildTypes {
        debug {
            if (providers.gradleProperty("managedTrial").isPresent) {
                applicationIdSuffix = ".managedtrial"
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        aidl = true
        compose = true
        buildConfig = true
    }

    sourceSets["androidTest"].assets.directories.add("$projectDir/schemas")

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            val jvmTmp = layout.buildDirectory.dir("tmp/unitTestJvm").get().asFile
            it.doFirst { jvmTmp.mkdirs() }
            it.systemProperty("java.io.tmpdir", jvmTmp.path)
            it.systemProperty("overwatch.repoRoot", rootDir.path)
            it.systemProperty("roborazzi.test.record", "true")
            it.useJUnit {
                val screenshots = "com.garulf.overwatch.screenshots.ScreenshotTest"
                if (providers.gradleProperty("screenshots").isPresent) includeCategories(screenshots) else excludeCategories(screenshots)
            }
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.tv.material)
    implementation(libs.tv.foundation)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.okhttp)
    implementation(libs.okhttp.tls)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.datastore.preferences)
    implementation(libs.work.runtime.ktx)
    implementation(libs.palette)
    implementation(libs.profileinstaller)
    implementation(libs.zxing.core)
    baselineProfile(project(":baselineprofile"))

    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.room.testing)
}
