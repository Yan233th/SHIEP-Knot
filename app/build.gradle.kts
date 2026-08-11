plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.yan233th.shiepknot"
    compileSdk = 36
    buildToolsVersion = "36.1.0"

    defaultConfig {
        applicationId = "io.github.yan233th.shiepknot"
        minSdk = 34
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0-dev"

        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    buildTypes {
        debug {
            vcsInfo.include = true
        }
        // Installable release for device pushes (smaller than debug). Until a
        // real upload keystore exists, sign with the local debug key.
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            vcsInfo.include = true
            signingConfig = signingConfigs.getByName("debug")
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
    implementation(platform("androidx.compose:compose-bom:2026.06.01"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material:material-icons-extended")
    testImplementation("junit:junit:4.13.2")
}
