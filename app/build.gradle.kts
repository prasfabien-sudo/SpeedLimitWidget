import com.android.build.api.variant.impl.VariantOutputImpl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "fr.speedlimitwidget"
    compileSdk = 36

    defaultConfig {
        applicationId = "fr.speedlimitwidget"
        minSdk = 26
        targetSdk = 36
        versionCode = 17
        versionName = "0.8.2"
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
}

// Nom explicite de l'APK produit (deployer.ps1 et README attendent SpeedLimitWidget.apk).
androidComponents {
    onVariants { variant ->
        val suffix = if (variant.buildType == "release") "-release" else ""
        variant.outputs.forEach { output ->
            (output as? VariantOutputImpl)?.outputFileName?.set("SpeedLimitWidget$suffix.apk")
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("com.google.android.material:material:1.13.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20260814")
}
