plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val shiepVersionCode = providers.gradleProperty("SHIEP_VERSION_CODE").orNull?.toInt() ?: 1
val shiepVersionName = providers.gradleProperty("SHIEP_VERSION_NAME").orNull ?: "0.1.0-dev"
// Local device installs may opt into the standard debug identity. Distribution
// builds stay unsigned here and are signed separately with apksigner.
val signReleaseWithDebug =
    providers.gradleProperty("SHIEP_SIGN_WITH_DEBUG").orNull == "true"

android {
    namespace = "io.github.yan233th.shiepknot"
    compileSdk = 36
    buildToolsVersion = "36.1.0"

    defaultConfig {
        applicationId = "io.github.yan233th.shiepknot"
        minSdk = 34
        targetSdk = 36
        versionCode = shiepVersionCode
        versionName = shiepVersionName

        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    buildTypes {
        debug {
            vcsInfo.include = true
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            vcsInfo.include = true
            if (signReleaseWithDebug) {
                signingConfig = signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
            // Keep Pipeline as a runnable ELF and hev as packaged by ndk-build.
            keepDebugSymbols += setOf(
                "**/libhev-socks5-tunnel.so",
                "**/libshiep_pipeline.so",
            )
        }
    }

    sourceSets {
        getByName("main") {
            jniLibs.directories.add(rootProject.file("native/out").absolutePath)
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.webkit:webkit:1.16.0")
    implementation(platform("androidx.compose:compose-bom:2026.06.01"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material:material-icons-extended")
    testImplementation("junit:junit:4.13.2")
    // The local Android test stub has no JSON parser for campus data fixtures.
    testImplementation("org.json:json:20250517")
}
