import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Explicit two-part MAJOR.MINOR release version & static F-Droid floor (gradle/libs.versions.toml)
val resolvedVersionName: String = libs.versions.appVersionName.get()
val minVersionCodeFloor: Int = libs.versions.appVersionCode.get().toInt()

// Strictly increasing positive integer versionCode:
// 1) CI/CD BUILD_NUMBER or GITHUB_RUN_NUMBER
// 2) Local Git commit count (`git rev-list --count HEAD`)
// 3) Baseline floor from libs.versions.toml (never decreases; cleanly parsed by F-Droid checkupdates)
val resolvedVersionCode: Int = run {
    val ciNumber = providers.environmentVariable("BUILD_NUMBER")
        .orElse(providers.environmentVariable("GITHUB_RUN_NUMBER"))
        .orNull
        ?.trim()
        ?.toIntOrNull()

    val gitCommitCount = if (ciNumber == null) {
        runCatching {
            val execOut = providers.exec {
                commandLine("git", "rev-list", "--count", "HEAD")
                isIgnoreExitValue = true
            }
            if (execOut.result.get().exitValue == 0) {
                execOut.standardOutput.asText.get().trim().toIntOrNull()
            } else {
                null
            }
        }.getOrNull()
    } else {
        null
    }

    maxOf(minVersionCodeFloor, ciNumber ?: gitCommitCount ?: minVersionCodeFloor)
}

android {
    namespace = "com.evidencerecorder.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.jinsu2005.bgav"
        minSdk = 29
        targetSdk = 36
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val releaseKeystorePath = providers.environmentVariable("BGAV_KEYSTORE_PATH").orNull?.trim().orEmpty()
    val releaseStorePass = providers.environmentVariable("BGAV_KEYSTORE_PASSWORD").orNull?.trim().orEmpty()
    val releaseKeyAlias = providers.environmentVariable("BGAV_KEY_ALIAS").orNull?.trim().orEmpty()
    val releaseKeyPass = providers.environmentVariable("BGAV_KEY_PASSWORD").orNull?.trim().orEmpty()
    val hasReleaseSigning = releaseKeystorePath.isNotEmpty() &&
        file(releaseKeystorePath).exists() &&
        releaseStorePass.isNotEmpty() &&
        releaseKeyAlias.isNotEmpty() &&
        releaseKeyPass.isNotEmpty()

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseKeystorePath)
                storePassword = releaseStorePass
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPass
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("github") {
            dimension = "distribution"
            buildConfigField("boolean", "ALLOW_ALL_FILES_ACCESS", "true")
            buildConfigField("boolean", "SHOW_GITHUB_UPDATER", "true")
            buildConfigField("String", "DIST_CHANNEL", "\"GitHub\"")
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        create("fdroid") {
            dimension = "distribution"
            buildConfigField("boolean", "ALLOW_ALL_FILES_ACCESS", "true")
            buildConfigField("boolean", "SHOW_GITHUB_UPDATER", "false")
            buildConfigField("String", "DIST_CHANNEL", "\"F-Droid\"")
            // Intentionally unsigned so F-Droid's official buildserver signs cleanly from source
            signingConfig = null
        }
        create("playstore") {
            dimension = "distribution"
            buildConfigField("boolean", "ALLOW_ALL_FILES_ACCESS", "false")
            buildConfigField("boolean", "SHOW_GITHUB_UPDATER", "false")
            buildConfigField("String", "DIST_CHANNEL", "\"Google Play\"")
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    dependenciesInfo {
        // Required by F-Droid reproducible FOSS builds: omit encrypted Google Play dependency blob
        includeInApk = false
        includeInBundle = false
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.datastore.preferences)

    implementation(libs.androidx.media3.muxer)
    implementation(libs.androidx.media3.container)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)

    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.register("printVersionInfo") {
    group = "versioning"
    description = "Outputs the resolved MAJOR.MINOR versionName and strictly increasing versionCode."
    doLast {
        println("App Version Info -> versionName: $resolvedVersionName | versionCode: $resolvedVersionCode")
    }
}
