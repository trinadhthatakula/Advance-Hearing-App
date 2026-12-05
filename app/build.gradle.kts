@file:Suppress("UnstableApiUsage")

import java.util.Properties
import com.android.build.api.dsl.ApplicationExtension

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

// Read version properties
val versionPropertiesFile = file("version.properties")
if (!versionPropertiesFile.exists()) {
    throw GradleException("version.properties not found in ${versionPropertiesFile.absolutePath}")
}
val versionProperties = Properties()
versionPropertiesFile.inputStream().use {
    versionProperties.load(it)
}

val appVersionCode = versionProperties.getProperty("APP_VERSION_CODE", "1").toInt()
val appVersionName: String = versionProperties.getProperty("APP_VERSION_NAME", "0.1.0")

configure<ApplicationExtension> {
    namespace = "com.thivyanstudios.hark"
    compileSdk {
        version = release(libs.versions.androidApi.get().toInt()) {
            minorApiLevel = libs.versions.androidApiMinor.get().toInt()
        }
    }
    buildToolsVersion = libs.versions.androidBuildTools.get()
    ndkVersion = libs.versions.ndk.get()

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    defaultConfig {
        // New, distinct app identity. The Kotlin/JNI source package stays
        // com.thivyanstudios.hark (see `namespace` above) so the native JNI
        // bindings (Java_com_thivyanstudios_hark_*) remain valid; only the
        // installable applicationId changes.
        applicationId = "com.thivyanstudios.advancehearing"
        minSdk = 28
        // Android's target SDK is a major API level, including on minor SDK releases.
        targetSdk = libs.versions.androidApi.get().toInt()
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Default status for debug builds
        buildConfigField("String", "BUILD_STATUS", "\"Release-Candidate\"")
        
        externalNativeBuild {
            cmake {
                arguments("-DANDROID_STL=c++_shared")
            }
        }
    }

    splits.abi {
        isEnable = true
        reset()
        include("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
        isUniversalApk = false
    }

    signingConfigs {
        val signingFile = rootProject.file("keystore.properties")
        if (signingFile.isFile) {
            val values = Properties().apply { signingFile.inputStream().use(::load) }
            val keys = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
            val missing = keys.filter { values.getProperty(it).isNullOrBlank() }
            if (missing.size < keys.size) {
                require(missing.isEmpty()) {
                    "Fill in the missing keystore.properties fields: ${missing.joinToString()}"
                }
                create("release") {
                    storeFile = rootProject.file(values.getProperty("storeFile"))
                    storePassword = values.getProperty("storePassword")
                    keyAlias = values.getProperty("keyAlias")
                    keyPassword = values.getProperty("keyPassword")
                }
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // For builds from the MAIN branch
            buildConfigField("String", "BUILD_STATUS", "\"Stable-Release\"")
        }
        create("beta") {
            initWith(getByName("release"))
            signingConfig = null
            matchingFallbacks += "release"
            // For builds from the BETA branch
            buildConfigField("String", "BUILD_STATUS", "\"Pre-Release\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        viewBinding = false
        compose = true
        buildConfig = true
        prefab = true // Needed for Oboe
    }

    externalNativeBuild {
        cmake {
            version = libs.versions.cmake.get()
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

// Hilt's separate javac processor must be able to read this project's Kotlin metadata.
configurations.matching { it.name.startsWith("hiltAnnotationProcessor") }.configureEach {
    resolutionStrategy.force(libs.kotlin.metadata.jvm.get())
}

dependencies {
    implementation(libs.androidx.core.ktx)
    // AppCompat is needed for Theme.Material3.DayNight.NoActionBar
    implementation(libs.androidx.appcompat)
    // Material is needed for Material3 themes in XML
    implementation(libs.material)
    
    // Lifecycle
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.process)
    
    // Compose
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    
    // Removed material-icons-extended to reduce bloat (using local XML instead)
    // implementation(libs.androidx.compose.material.icons.extended)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    // DataStore
    implementation(libs.androidx.datastore.preferences)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Splash Screen
    implementation(libs.androidx.core.splashscreen)
    
    // Networking
    implementation(libs.okhttp)
    
    // Oboe
    implementation(libs.oboe)

    testImplementation(libs.junit)
    testImplementation(libs.turbine)
    testImplementation(libs.mockito.kotlin)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
