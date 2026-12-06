plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("com.google.gms.google-services")
}

android {
    namespace = "com.example.moneytracker"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.moneytracker"
        minSdk = 26
        targetSdk = 36
        versionCode = 130
        versionName = "2.97.2"
        // CARTO basemap key: injected at build time from the CARTO_API_KEY
        // secret (never committed). Empty on local builds without it.
        val cartoKey: String = (project.findProperty("CARTO_API_KEY") as String?)
            ?: System.getenv("CARTO_API_KEY") ?: ""
        buildConfigField("String", "CARTO_API_KEY", "\"$cartoKey\"")
    }

    // Distribution flavors:
    // - github: sideload APK with in-app self-update from GitHub Releases.
    // - play: Play Store bundle; self-update removed (Play policy forbids it).
    flavorDimensions += "dist"
    productFlavors {
        create("github") {
            dimension = "dist"
            buildConfigField("Boolean", "SELF_UPDATE_ENABLED", "true")
        }
        create("play") {
            dimension = "dist"
            buildConfigField("Boolean", "SELF_UPDATE_ENABLED", "false")
        }
    }

    signingConfigs {
        // Permanent family key: every build uses it so updates always
        // install cleanly and Google Sign-In keeps working. Also used as
        // the Play upload key.
        // The key file lives in GitHub Actions secrets (SIGNING_P12_B64),
        // never in git — do NOT commit it. Do NOT reuse it for other apps.
        create("family") {
            storeFile = file("moneytracker.p12")
            storePassword = "moneytracker"
            keyAlias = "moneytracker"
            keyPassword = "moneytracker"
            storeType = "PKCS12"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("family")
        }
        release {
            signingConfig = signingConfigs.getByName("family")
            // Shrinks the ~23 MB debug bloat (icons-extended etc.) for store
            // builds. Debug stays unminified for readable crash logs.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    debugImplementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3:1.3.1")
    implementation("androidx.compose.material:material-icons-extended:1.7.6")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.7.3")

    // Family sync (Firebase Auth + Firestore) and Google Sign-In.
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth-ktx")
    implementation("com.google.firebase:firebase-firestore-ktx")
    implementation("com.google.android.gms:play-services-auth:21.2.0")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("org.osmdroid:osmdroid-android:6.1.20")

    // Encrypted API-key storage (U-M1, v2.93).
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
}
