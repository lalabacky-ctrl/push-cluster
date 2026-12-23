plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

base { archivesName = "push-cluster" }

android {
    namespace = "vn.pushcluster"
    compileSdk = 35

    defaultConfig {
        applicationId = "vn.pushcluster"
        // Head unit chạy Android 9; giữ target 28 như Sunray để không dính các giới hạn mới hơn.
        minSdk = 28
        targetSdk = 28
        versionCode = 2
        versionName = "1.1.0"
    }

    signingConfigs {
        // Khoá test CÔNG KHAI của AOSP, cũng là khoá đã ký firmware của xe và Sunray. Không phải bí mật.
        create("aospPlatformTest") {
            storeFile = rootProject.file("signing/aosp-platform-test.p12")
            storePassword = "android"
            keyAlias = "platform"
            keyPassword = "android"
        }
    }

    flavorDimensions += "access"
    productFlavors {
        // Chạy với uid hệ thống như Sunray (xem src/system/AndroidManifest.xml): tự đẩy lên cluster.
        create("system") {
            dimension = "access"
            buildConfigField("boolean", "SYSTEM_UID", "true")
        }
        // App thường, không quyền đặc biệt: nhờ Sunray đẩy hộ.
        create("user") {
            dimension = "access"
            buildConfigField("boolean", "SYSTEM_UID", "false")
        }
    }

    buildTypes {
        debug { signingConfig = signingConfigs.getByName("aospPlatformTest") }
        release {
            signingConfig = signingConfigs.getByName("aospPlatformTest")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests { isIncludeAndroidResources = true } }
    // App cài tay lên xe, không lên Google Play.
    lint { disable += setOf("ExpiredTargetSdkVersion", "OldTargetApi") }
    packaging { resources.excludes += setOf("META-INF/**", "kotlin/**", "DebugProbesKt.bin") }
}

dependencies {
    implementation("com.google.zxing:core:3.5.3") // vẽ mã QR cho trang báo cáo
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
}
