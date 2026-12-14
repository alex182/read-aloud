import com.android.build.api.artifact.SingleArtifact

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
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Pixel 8a is arm64; x86_64 is for the emulator. -Preadaloud.abis=arm64-v8a builds
        // a phone-only APK (scripts/release.sh does this), which is ~60 MB smaller.
        val abis = (findProperty("readaloud.abis") as String?) ?: "arm64-v8a,x86_64"
        ndk { abiFilters += abis.split(",").map { it.trim() } }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signed with the debug key until T16 sets up a real one; this build only ever
            // goes onto the emulator or the user's own phone.
            signingConfig = signingConfigs.getByName("debug")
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
 * Fails the build if the merged manifest asks for any network permission. The app must never
 * be able to send text, images or audio off the phone (TICKETS.md §0.1). Libraries that declare
 * INTERNET get it removed in AndroidManifest.xml with tools:node="remove"; this checks that
 * nothing slipped through.
 */
abstract class CheckNoNetworkPermission : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mergedManifest: RegularFileProperty

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val forbidden =
            listOf(
                "android.permission.INTERNET",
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
        report.get().asFile.writeText("ok\n")
    }
}

androidComponents {
    onVariants { variant ->
        val name = variant.name.replaceFirstChar { it.uppercase() }
        val task =
            tasks.register<CheckNoNetworkPermission>("check${name}NoNetworkPermission") {
                mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
                report.set(layout.buildDirectory.file("reports/no-network/${variant.name}.txt"))
            }
        tasks.matching { it.name == "assemble$name" || it.name == "check" }.configureEach { dependsOn(task) }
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
    // On-device TTS; fetched and checksummed by scripts/fetch-models.sh.
    implementation(files("libs/sherpa-onnx.aar"))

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
