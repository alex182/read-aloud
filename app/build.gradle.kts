import com.android.build.api.artifact.SingleArtifact
import java.util.Properties

// AGP 9 built-in Kotlin: no org.jetbrains.kotlin.android plugin here.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.readaloud"
    compileSdk = libs.versions.sdk.compile.get().toInt()
    compileSdkMinor = libs.versions.sdk.compileMinor.get().toInt()
    buildToolsVersion = libs.versions.build.tools.get()

    defaultConfig {
        applicationId = "dev.readaloud"
        minSdk = libs.versions.sdk.min.get().toInt()
        targetSdk = libs.versions.sdk.target.get().toInt()
        // The release workflow passes its run number, so that each release installs over the last.
        versionCode = (findProperty("readaloud.versionCode") as String?)?.toInt() ?: 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Pixel 8a is arm64; x86_64 is for the emulator. -Preadaloud.abis=arm64-v8a builds
        // a phone-only APK (scripts/release.sh does this), which is ~60 MB smaller.
        val abis = (findProperty("readaloud.abis") as String?) ?: "arm64-v8a,x86_64"
        ndk { abiFilters += abis.split(",").map { it.trim() } }
    }

    // The release key: keystore.properties + keystore/ at the repo root, both git-ignored,
    // made once by scripts/make-keystore.sh. Without them release builds use the debug key.
    val keystoreProps = rootProject.file("keystore.properties")
    val releaseSigning =
        if (keystoreProps.exists()) {
            val p = Properties().apply { keystoreProps.inputStream().use { load(it) } }
            signingConfigs.create("release") {
                storeFile = rootProject.file(p.getProperty("storeFile"))
                storePassword = p.getProperty("storePassword")
                keyAlias = p.getProperty("keyAlias")
                keyPassword = p.getProperty("keyPassword")
            }
        } else {
            logger.warn("keystore.properties not found: release build signed with the debug key")
            signingConfigs.getByName("debug")
        }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = releaseSigning
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // Voice models are already compressed (or don't compress well); keep them stored
        // so they can be copied out quickly.
        noCompress += listOf("onnx")
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

/**
 * Fails the build if the merged manifest lets anything but the barcode lookup use the network
 * (TICKETS.md §0.1): no network permission other than INTERNET, the site list in
 * network_security_config.xml in place, and none of the uploader that ML Kit brings along to
 * send usage data to Google.
 */
abstract class CheckNetworkUse : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mergedManifest: RegularFileProperty

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val forbidden =
            listOf(
                "android.permission.ACCESS_NETWORK_STATE",
                "android.permission.ACCESS_WIFI_STATE",
                "android.permission.ACCESS_LOCAL_NETWORK"
            )
        val text = mergedManifest.get().asFile.readText()
        val found =
            Regex("""<uses-permission[^>]*android:name="([^"]+)"""")
                .findAll(text)
                .map { it.groupValues[1] }
                .filter { it in forbidden }
                .toList()
        if (found.isNotEmpty()) {
            throw GradleException("Network permission in merged manifest: $found (see TICKETS.md 0.1)")
        }
        if ("CctBackendFactory" in text) {
            throw GradleException("ML Kit's usage data uploader is in the merged manifest (see TICKETS.md 0.1)")
        }
        if ("android:networkSecurityConfig=\"@xml/network_security_config\"" !in text) {
            throw GradleException("network_security_config is missing from the merged manifest (see TICKETS.md 0.1)")
        }
        report.get().asFile.writeText("ok\n")
    }
}

/** Fails the build if an APK is over the size budget (T16): catches a model or ABI slipping in. */
abstract class CheckApkSize : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val apkDir: DirectoryProperty

    @get:Input
    abstract val maxMegabytes: Property<Int>

    @TaskAction
    fun check() {
        val apks = apkDir.get().asFile.walk().filter { it.extension == "apk" }.toList()
        for (apk in apks) {
            val mb = apk.length() / 1_000_000.0
            logger.lifecycle("APK size: ${apk.name} %.1f MB (budget ${maxMegabytes.get()} MB)".format(mb))
            if (mb > maxMegabytes.get()) {
                throw GradleException(
                    "${apk.name} is %.1f MB, over the ${maxMegabytes.get()} MB budget (docs/perf.md)".format(mb)
                )
            }
        }
    }
}

androidComponents {
    onVariants { variant ->
        val name = variant.name.replaceFirstChar { it.uppercase() }
        val task =
            tasks.register<CheckNetworkUse>("check${name}NetworkUse") {
                mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
                report.set(layout.buildDirectory.file("reports/network-use/${variant.name}.txt"))
            }
        tasks.matching { it.name == "assemble$name" || it.name == "check" }.configureEach { dependsOn(task) }
        if (variant.buildType == "release") {
            val sizeCheck =
                tasks.register<CheckApkSize>("check${name}ApkSize") {
                    apkDir.set(variant.artifacts.get(SingleArtifact.APK))
                    // Phone build (arm64 only) is ~144 MB (31 MB of it the PaddleOCR models); both ABIs ~192 MB.
                    val phoneOnly = (findProperty("readaloud.abis") as String?)?.trim() == "arm64-v8a"
                    maxMegabytes.set(if (phoneOnly) 155 else 205)
                }
            tasks.matching { it.name == "assemble$name" }.configureEach { finalizedBy(sizeCheck) }
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    // On-device OCR, model bundled in the APK.
    implementation(libs.mlkit.text.recognition)
    // Finds barcodes, also with its model in the APK.
    implementation(libs.mlkit.barcode.scanning)
    // On-device TTS; fetched and checksummed by scripts/fetch-models.sh.
    implementation(files("libs/sherpa-onnx.aar"))
    implementation(files("libs/onnxruntime-java.jar"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui.base)
    implementation(libs.compose.material3)
    implementation(libs.compose.preview)
    debugImplementation(libs.compose.tooling)

    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.test.junit4)
    androidTestImplementation(libs.compose.test.a11y)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    debugImplementation(libs.compose.test.manifest)
}
