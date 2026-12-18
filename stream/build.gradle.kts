import java.net.URI
import java.security.MessageDigest
import java.util.zip.ZipInputStream

plugins {
    alias(libs.plugins.android.library)
}

val depsUrl = "https://github.com/moonlight-stream/moonlight-mobile-deps/releases/download/v1/moonlight-android-deps.zip"
val depsSha256 = "9e161ba68bc757430a24001cc19c006ffa44e8edffdbfebbcb29872dc600f9e5"
val depsDir = layout.buildDirectory.dir("moonlight-deps")

abstract class SetupStreamDeps : DefaultTask() {
    @get:Input
    abstract val url: Property<String>

    @get:Input
    abstract val sha256: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun download() {
        val bytes = URI(url.get()).toURL().openStream().use { it.readBytes() }
        val actual = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        if (actual != sha256.get()) throw GradleException("Streaming deps checksum mismatch: $actual")
        val root = outputDir.get().asFile.toPath().toAbsolutePath().normalize()
        root.toFile().deleteRecursively()
        ZipInputStream(bytes.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.forEach { entry ->
                val target = root.resolve(entry.name).normalize()
                if (!target.startsWith(root)) throw GradleException("Bad zip entry ${entry.name}")
                if (entry.isDirectory) {
                    target.toFile().mkdirs()
                } else {
                    target.parent.toFile().mkdirs()
                    target.toFile().outputStream().use { zip.copyTo(it) }
                }
            }
        }
    }
}

val setupStreamDeps = tasks.register<SetupStreamDeps>("setupStreamDeps") {
    url.set(depsUrl)
    sha256.set(depsSha256)
    outputDir.set(depsDir)
}

android {
    namespace = "com.limelight"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    ndkVersion = "29.0.14206865"

    defaultConfig {
        minSdk = 31
        consumerProguardFiles("consumer-rules.pro")
        ndk {
            abiFilters += listOf("armeabi-v7a", "arm64-v8a")
        }
        externalNativeBuild {
            ndkBuild {
                arguments += "MOONLIGHT_DEPS_DIR=${depsDir.get().asFile.absolutePath}"
            }
        }
    }

    externalNativeBuild {
        ndkBuild {
            path = file("src/main/jni/Android.mk")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

tasks.configureEach {
    if (name == "preBuild" || name.startsWith("configureNdkBuild") || name.startsWith("buildNdkBuild") ||
        name.startsWith("externalNativeBuild")
    ) {
        dependsOn(setupStreamDeps)
    }
}

dependencies {
    implementation(libs.jcodec)
}
