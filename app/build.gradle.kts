plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.grokmaus.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.openmausbot"
        minSdk = 26
        targetSdk = 35
        versionCode = 17
        versionName = "1.3.6"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    applicationVariants.all {
        val variantName = buildType.name
        val verName = versionName
        outputs.all {
            val out = this as com.android.build.gradle.internal.api.BaseVariantOutputImpl
            out.outputFileName = "testMausBot-Android-v${verName}-${variantName}.apk"
        }
    }

    signingConfigs {
        create("release") {
            val ks = System.getenv("OMB_KEYSTORE_FILE")
            if (!ks.isNullOrBlank()) {
                val storePass = System.getenv("OMB_KEYSTORE_PASSWORD")
                val alias = System.getenv("OMB_KEY_ALIAS")
                val keyPass = System.getenv("OMB_KEY_PASSWORD")
                if (storePass.isNullOrBlank() || alias.isNullOrBlank() || keyPass.isNullOrBlank()) {
                    throw GradleException(
                        "release signing env incomplete: OMB_KEYSTORE_PASSWORD / OMB_KEY_ALIAS / OMB_KEY_PASSWORD must all be set when OMB_KEYSTORE_FILE is set"
                    )
                }
                storeFile = file(ks)
                storePassword = storePass
                keyAlias = alias
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = if (!System.getenv("OMB_KEYSTORE_FILE").isNullOrBlank()) {
                signingConfigs.getByName("release")
            } else if (!System.getenv("CI").isNullOrBlank()) {
                // M1: CI 里绝不静默回退 debug 签名——缺 keystore 直接构建失败。
                throw GradleException(
                    "release signing env missing: OMB_KEYSTORE_FILE / OMB_KEYSTORE_PASSWORD / OMB_KEY_ALIAS / OMB_KEY_PASSWORD must be set in CI"
                )
            } else {
                // 本地开发（非 CI）保留 debug 签名，行为与基线一致。
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.navigation:navigation-compose:2.8.3")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-sse:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("io.coil-kt:coil-compose:2.7.0")

    // 离线零 GMS 二维码扫描（兼容国行 OPPO）
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("com.google.zxing:core:3.5.3")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
