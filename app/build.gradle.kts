plugins {
    id("com.android.application")
    id("kotlin-android")
    id("kotlin-parcelize")
    id("com.google.devtools.ksp")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.dagger.hilt.android")
}

import java.util.Properties
import java.io.FileInputStream

val keystoreProperties = Properties()
val officialRelease = providers.gradleProperty("officialRelease").orNull.toBoolean()
val viewerTestVariant = providers.gradleProperty("viewerTestVariant").orNull?.lowercase()
val imageLoadDiagnostic = viewerTestVariant == "nocachetrace"
val imageSchedulingProbe = providers.gradleProperty("imageSchedulingProbe").orNull.toBoolean()
require(!imageSchedulingProbe || imageLoadDiagnostic) { "Scheduling probe requires nocachetrace" }
val nativeGpuFitProbe = providers.gradleProperty("nativeGpuFitProbe").orNull.toBoolean()
require(!nativeGpuFitProbe || imageLoadDiagnostic) { "GPU fit probe requires nocachetrace" }
val nativeExactFitProbe = providers.gradleProperty("nativeExactFitProbe").orNull.toBoolean()
require(!nativeExactFitProbe || imageLoadDiagnostic) { "Exact fit probe requires nocachetrace" }
require(!imageLoadDiagnostic || !officialRelease) { "Use nocachetrace without officialRelease" }
// Legacy DC-only experiment stays isolated; ship the validated adaptive fit path.
val jpegDcPreviewEnabled = !officialRelease && viewerTestVariant == "trace" &&
    providers.gradleProperty("jpegDcPreview").orNull.toBoolean()
val jpegFitPreviewEnabled = providers.gradleProperty("jpegFitPreview").orNull
    ?.toBooleanStrictOrNull() ?: true
val viewerMetricsEnabled = !officialRelease && (
    imageLoadDiagnostic ||
    viewerTestVariant == "trace" ||
        viewerTestVariant == "testtrace" ||
        viewerTestVariant == "compressed" ||
        viewerTestVariant == "zoomtrace" ||
        viewerTestVariant == "jpegindextrace" ||
        viewerTestVariant == "ssivlite"
    )
val indexedImageDiagnosticsEnabled = !officialRelease && (
    viewerTestVariant == "jpegindex" || viewerTestVariant == "jpegindextrace"
    )
val keystorePropertiesFile = rootProject.file("key.properties")
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
}

android {
    namespace = "com.pixel.gallery"
    testBuildType = if (imageLoadDiagnostic) "release" else "debug"
    compileSdk = 36

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = JavaVersion.VERSION_17.toString()
    }

    defaultConfig {
        applicationId = when (viewerTestVariant) {
            "albumgroups" -> "com.pixel.gallery.shortcuts.albumgroups.test"
            "nocachetrace" -> "com.pixel.gallery.shortcuts.loadtrace.nocache"
            "test" -> "com.pixel.gallery.shortcuts.test"
            "testtrace" -> "com.pixel.gallery.shortcuts.test"
            "simplemerge" -> "com.pixel.gallery.shortcuts.simplegallerymerge"
            "trace" -> "com.pixel.gallery.shortcuts.codextrace"
            "clean" -> "com.pixel.gallery.shortcuts.codexclean"
            "compressed" -> "com.pixel.gallery.shortcuts.codexcompressed"
            "zoomtrace" -> "com.pixel.gallery.shortcuts.zoomtrace"
            "jpegindex" -> "com.pixel.gallery.shortcuts.jpegindextest"
            "fastpreview" -> "com.pixel.gallery.shortcuts.fastpreviewtest"
            "ssivlite" -> "com.pixel.gallery.shortcuts.ssivlite.test"
            "jpegindextrace" -> "com.pixel.gallery.shortcuts.jpegindextest"
            else -> "com.pixel.gallery.shortcuts"
        }
        manifestPlaceholders["appLabel"] = when (viewerTestVariant) {
            "albumgroups" -> "Gallery Shortcuts Groups Test"
            "simplemerge" -> "Gallery Test"
            "nocachetrace" -> "Pixel Shortcuts Load Diagnostic"
            "test" -> "Gallery Shortcuts Test"
            "testtrace" -> "Gallery Shortcuts Test Trace"
            "trace" -> "Pixel Shortcuts Trace"
            "clean" -> "Pixel Shortcuts Clean"
            "compressed" -> "Pixel Shortcuts Compressed"
            "zoomtrace" -> "Pixel Shortcuts Zoom Trace"
            "jpegindex" -> "Pixel Shortcuts Indexed Image"
            "jpegindextrace" -> "Pixel Shortcuts Indexed Trace"
            "fastpreview" -> "Pixel Shortcuts Fast Preview"
            "ssivlite" -> "Pixel Shortcuts SSIV Lite Test"
            else -> "Gallery"
        }
        buildConfigField("boolean", "VIEWER_METRICS_ENABLED", viewerMetricsEnabled.toString())
        buildConfigField("boolean", "IMAGE_LOAD_NO_CACHE", imageLoadDiagnostic.toString())
        buildConfigField("boolean", "NATIVE_GPU_FIT_PROBE", nativeGpuFitProbe.toString())
        buildConfigField("boolean", "NATIVE_EXACT_FIT_PROBE", nativeExactFitProbe.toString())
        manifestPlaceholders["diagnosticsProfileable"] = imageLoadDiagnostic.toString()
        buildConfigField("boolean", "JPEG_DC_PREVIEW_ENABLED", jpegDcPreviewEnabled.toString())
        buildConfigField("boolean", "JPEG_FIT_PREVIEW_ENABLED", jpegFitPreviewEnabled.toString())
        buildConfigField(
            "boolean",
            "LARGE_IMAGE_COLD_TEST_DEFAULT",
            (viewerTestVariant == "ssivlite").toString(),
        )
        buildConfigField(
            "boolean",
            "INDEXED_IMAGE_DIAGNOSTICS_ENABLED",
            indexedImageDiagnosticsEnabled.toString(),
        )
        minSdk = 26
        targetSdk = 35
        testInstrumentationRunner = if (imageSchedulingProbe)
            "com.pixel.gallery.integration.ImageSchedulingProbe"
        else "com.pixel.gallery.integration.QuickSortSafetyInstrumentation"
        versionCode = 2104
        versionName = "4.3.7.15-multi-entry"
    }

    signingConfigs {
        create("release") {
            keyAlias = keystoreProperties["keyAlias"] as String? ?: System.getenv("KEY_ALIAS")
            keyPassword = keystoreProperties["keyPassword"] as String? ?: System.getenv("KEY_PASSWORD")
            storePassword = keystoreProperties["storePassword"] as String? ?: System.getenv("STORE_PASSWORD")
            
            val storeFileProp = keystoreProperties["storeFile"] as String?
            if (storeFileProp != null) {
                storeFile = rootProject.file(storeFileProp)
            } else {
                val storeFileEnv = System.getenv("STORE_FILE")
                if (storeFileEnv != null) {
                    storeFile = rootProject.file(storeFileEnv)
                }
            }

            // Force enable V1 and V2 to match Flutter's behavior
            // V3 and V4 are disabled to avoid installation issues with manual updates
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = false
            enableV4Signing = false
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
            isUniversalApk = true
        }
    }

    buildTypes {
        release {
            val releaseConfig = signingConfigs.getByName("release")
            if (releaseConfig.storeFile != null && releaseConfig.storeFile!!.exists()) {
                signingConfig = releaseConfig
            } else {
                signingConfig = signingConfigs.getByName("debug")
                println("Release keystore not found at ${releaseConfig.storeFile}. Using debug signing config.")
            }
        }
        debug {
            // Keep the ordinary development build alongside the installed app.
            // Named viewer experiments already use dedicated package IDs above.
            if (viewerTestVariant == null) {
                applicationIdSuffix = ".test"
                manifestPlaceholders["appLabel"] = "Gallery Test"
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    dependenciesInfo {
        // Disables dependency metadata when building APKs (for IzzyOnDroid/F-Droid)
        includeInApk = false
        // Disables dependency metadata when building Android App Bundles (for Google Play)
        includeInBundle = false
    }

    packaging {
        jniLibs {
            // Keep native libraries uncompressed so AGP can align them for
            // direct loading on devices with 16 KB memory pages.
            useLegacyPackaging = false
        }
    }

    // Keep a single-ABI arm64 release on the same version-code track as
    // historical arm64 splits, so changing packaging does not cause a downgrade.
    applicationVariants.all {
        val variant = this
        variant.outputs.map { it as com.android.build.gradle.internal.api.ApkVariantOutputImpl }.forEach { output ->
            val abi = output.getFilter(com.android.build.OutputFile.ABI)
                ?: if (variant.buildType.name == "release" && !officialRelease) "arm64-v8a" else null
            if (abi != null) {
                val abiMultiplier = when (abi) {
                    "armeabi-v7a" -> 1
                    "arm64-v8a" -> 2
                    "x86" -> 3
                    "x86_64" -> 4
                    else -> 0
                }
                if (abiMultiplier > 0) {
                    output.versionCodeOverride = (variant.versionCode ?: 0) + abiMultiplier * 1000
                }
            }
        }
    }
}

dependencies {
    implementation("com.google.android.material:material:1.14.0")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")
    
    // Compose
    val composeBom = platform("androidx.compose:compose-bom:2025.02.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3:1.5.0-alpha17")
    implementation("androidx.compose.material3:material3-adaptive-navigation-suite")
    implementation("androidx.compose.material:material-icons-extended")
    
    // Core & Lifecycle
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    
    // Room
    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    // Hilt
    val hiltVersion = "2.55"
    implementation("com.google.dagger:hilt-android:$hiltVersion")
    ksp("com.google.dagger:hilt-android-compiler:$hiltVersion")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")

    // DataStore
    implementation("androidx.datastore:datastore-preferences:1.1.2")

    // Media3 (ExoPlayer)
    val media3Version = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-ui:$media3Version")
    implementation("androidx.media3:media3-common:$media3Version")
    implementation("org.videolan.android:libvlc-all:3.7.8")

    // Biometric
    implementation("androidx.biometric:biometric:1.2.0-alpha05")
    
    // Immutable collections & Tracing (needed for local subsampling source compilation)
    implementation("org.jetbrains.kotlinx:kotlinx-collections-immutable:0.3.8")
    implementation("androidx.tracing:tracing-ktx:1.2.0")
    
    // Utilities
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("com.commonsware.cwac:document:0.5.0")
    implementation("com.drewnoakes:metadata-extractor:2.19.0")
    implementation("com.belerweb:pinyin4j:2.5.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")

    // Image loading
    implementation("com.github.bumptech.glide:glide:4.16.0")
    implementation("com.github.bumptech.glide:compose:1.0.0-beta01")
    ksp("com.github.bumptech.glide:ksp:4.16.0")
    implementation("me.saket.telephoto:zoomable-image-glide:0.14.0") {
        exclude(group = "me.saket.telephoto", module = "sub-sampling-image")
    }
    implementation(project(":ssiv-pixel"))
    implementation(project(":indexed-jpeg"))
    implementation(project(":indexed-png"))
    implementation(project(":indexed-tiff"))
    implementation(project(":indexed-webp"))
    implementation(project(":indexed-raw"))
    implementation(project(":indexed-heif"))
    implementation(project(":indexed-bmp"))
    implementation(project(":indexed-jxl"))
    
    // Other formats
    val tiffFile = file("libs/Android-TiffBitmapFactory-424b18a4ae.aar")
    if (tiffFile.exists()) {
        implementation(files(tiffFile))
    } else {
        implementation("com.github.deckerst:Android-TiffBitmapFactory:424b18a4ae")
    }

    val svgFile = file("libs/androidsvg-c7e58e8e59.aar")
    val svgJarFile = file("libs/androidsvg-c7e58e8e59.jar")
    if (svgFile.exists()) {
        implementation(files(svgFile))
    } else if (svgJarFile.exists()) {
        implementation(files(svgJarFile))
    } else {
        implementation("com.github.deckerst:androidsvg:c7e58e8e59")
    }

    implementation("org.osmdroid:osmdroid-android:6.1.18")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
}

// The focused player suite can run independently of legacy instrumentation hosts.
if (providers.gradleProperty("playerChecksOnly").orNull == "true") {
    android.defaultConfig.testInstrumentationRunner = "com.pixel.gallery.integration.VideoPlayerInstrumentation"
    android.sourceSets.getByName("androidTest").apply {
        java.setSrcDirs(emptyList<String>())
        assets.setSrcDirs(listOf("src/playerTest/assets"))
        manifest.srcFile("src/playerTest/AndroidManifest.xml")
    }
    kotlin.sourceSets.getByName("androidTest").kotlin.setSrcDirs(listOf("src/playerTest/kotlin"))
}
