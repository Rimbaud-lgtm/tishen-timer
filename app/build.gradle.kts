import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
}

android {
    namespace = "app.local.narutosubstitutiontimer"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.local.narutosubstitutiontimer.v2"
        minSdk = 29
        targetSdk = 36
        versionCode = 100
        versionName = "1.0.0-beta1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            // Installed directly on a phone for testing. Unlike a debug build it runs at full speed.
            // By default it is signed with the debug key of whichever machine builds it, which is only good for
            // your own phone. Released APKs are built with -PunsignedRelease and signed by tools/release/sign.sh.
            signingConfig = if (providers.gradleProperty("unsignedRelease").isPresent) {
                null
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }
    // Test exactly what gets installed.
    testBuildType = "release"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// The painted match screen is used by the desktop tests and by the test on a device.
android {
    sourceSets {
        getByName("test").kotlin.directories.add("src/sharedTest/java")
        getByName("androidTest").kotlin.directories.add("src/sharedTest/java")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
