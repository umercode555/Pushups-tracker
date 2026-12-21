import java.net.URI
import java.security.MessageDigest
import java.util.Base64
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Upload key: pushr/keystore.properties (git-ignored) or environment variables (CI).
val keyProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(prop: String, env: String): String? = keyProps.getProperty(prop) ?: System.getenv(env)
val uploadStore = signingValue("storeFile", "PUSHR_STORE_FILE")?.takeIf { it.isNotBlank() }

// Face detector and font, fetched once at build time, checksum-verified and packed into the app.
val vendorDir = layout.buildDirectory.dir("generated/vendorAssets")
val fetchWebVendor by tasks.registering {
    val out = vendorDir
    outputs.dir(out)
    inputs.property("versions", "tasks-vision 0.10.14, blaze_face_short_range/1, bricolage 5.3.2")
    doLast {
        fun download(url: String, to: File) {
            to.parentFile.mkdirs()
            URI(url).toURL().openStream().use { i -> to.outputStream().use { i.copyTo(it) } }
        }
        fun npm(url: String, sha512: String, name: String): File {
            val tgz = temporaryDir.resolve("$name.tgz")
            download(url, tgz)
            val actual = Base64.getEncoder()
                .encodeToString(MessageDigest.getInstance("SHA-512").digest(tgz.readBytes()))
            check(actual == sha512) { "Checksum mismatch for $url" }
            return tgz
        }
        val vendor = out.get().asFile.resolve("www/vendor")
        vendor.deleteRecursively()

        val vision = npm(
            "https://registry.npmjs.org/@mediapipe/tasks-vision/-/tasks-vision-0.10.14.tgz",
            "vOifgZhkndgybdvoRITzRkIueWWSiCKuEUXXK6Q4FaJsFvRJuwgg++vqFUMlL0Uox62U5aEXFhHxlhV7Ja5e3Q==",
            "tasks-vision"
        )
        copy {
            from(tarTree(resources.gzip(vision))) {
                include("package/vision_bundle.mjs", "package/wasm/vision_*")
                eachFile { path = path.removePrefix("package/") }
                includeEmptyDirs = false
            }
            into(vendor)
        }
        download(
            "https://storage.googleapis.com/mediapipe-models/face_detector/blaze_face_short_range/float16/1/blaze_face_short_range.tflite",
            vendor.resolve("blaze_face_short_range.tflite")
        )

        val font = npm(
            "https://registry.npmjs.org/@fontsource-variable/bricolage-grotesque/-/bricolage-grotesque-5.3.2.tgz",
            "Q4zdPkiFwxUc4xSvYU5fUrmBErcyiB/Il1ovE91Esz5GG/IzVHRK5GJsYmc/TINqlWnoM8UVqJkpjP7x2awYIQ==",
            "bricolage"
        )
        copy {
            from(tarTree(resources.gzip(font))) {
                include("package/files/bricolage-grotesque-latin-wght-normal.woff2", "package/LICENSE")
                eachFile { path = name }
                includeEmptyDirs = false
            }
            into(vendor.resolve("font"))
        }
    }
}

android {
    namespace = "com.pushr.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.pushr.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "1.2"
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("pushr-debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (uploadStore != null) {
            create("upload") {
                storeFile = rootProject.file(uploadStore)
                storePassword = signingValue("storePassword", "PUSHR_STORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "PUSHR_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "PUSHR_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without an upload key the bundle is left unsigned (Play will not accept it).
            signingConfig = signingConfigs.findByName("upload")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    sourceSets["main"].assets.srcDir(vendorDir)
}

tasks.named("preBuild") { dependsOn(fetchWebVendor) }

dependencies {
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("androidx.webkit:webkit:1.13.0")
}
