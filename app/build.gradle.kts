plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
    id("com.google.gms.google-services")
}

// CI-তে (GitHub Actions) এই environment variable গুলো সেট হয়; লোকালে না থাকলে ডিফল্ট ডিবাগ কী চলে
val ksFile: String? = System.getenv("KEYSTORE_FILE")

// ট্যাগ (যেমন v1.2) থেকে ভার্সন নাম, নইলে "1.0"
val tagName: String? = System.getenv("GITHUB_REF_NAME")
    ?.removePrefix("v")?.takeIf { it.matches(Regex("[0-9][0-9.]*")) }

// Cloudinary (ছবি আপলোড): শুধু cloud name ও UNSIGNED upload preset — API secret কখনো অ্যাপে রাখবেন না
fun cfg(name: String): String =
    (System.getenv(name) ?: (project.findProperty(name) as String?) ?: "").filter { it.isLetterOrDigit() || it == '-' || it == '_' }

// আপডেট-খোঁজার জন্য GitHub রিপোজিটরি ("মালিক/রিপো")। GitHub Actions-এ GITHUB_REPOSITORY নিজে সেট থাকে;
// লোকালে gradle.properties-এ GITHUB_REPO=মালিক/রিপো দিলে চলবে। ফাঁকা থাকলে আপডেট-চেক বন্ধ থাকে।
val githubRepo: String = (System.getenv("GITHUB_REPOSITORY") ?: (project.findProperty("GITHUB_REPO") as String?) ?: "")
    .filter { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' || it == '/' }

android {
    namespace = "com.example.khata"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.khata"   // Firebase-এ যে প্যাকেজ নামে অ্যাপ যোগ করেছেন, সেটাই রাখুন
        minSdk = 26
        targetSdk = 34
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()   // প্রতি বিল্ডে বাড়ে, তাই আপডেট ইনস্টল হয়
        versionName = tagName ?: "1.0"
        buildConfigField("String", "CLOUDINARY_CLOUD_NAME", "\"${cfg("CLOUDINARY_CLOUD_NAME")}\"")
        buildConfigField("String", "GITHUB_REPO", "\"$githubRepo\"")
        buildConfigField("String", "CLOUDINARY_UPLOAD_PRESET", "\"${cfg("CLOUDINARY_UPLOAD_PRESET")}\"")
    }

    signingConfigs {
        if (ksFile != null) {
            create("ci") {
                storeFile = file(ksFile)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD") ?: System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // একই কী দিয়ে সই করলে SHA-1 একই থাকে, তাই CI-এর ডিবাগ APK-তেও Google লগইন চলে
            if (ksFile != null) signingConfig = signingConfigs.getByName("ci")
        }
        release {
            isMinifyEnabled = false   // চালু করলে আগে ভালো করে পরীক্ষা করুন (proguard-rules.pro আছে)
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (ksFile != null) signingConfig = signingConfigs.getByName("ci")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }   // Kotlin 1.9.24 এর জন্য

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

// Room স্কিমা এক্সপোর্ট (ভবিষ্যতে মাইগ্রেশন লেখার জন্য)
ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    // Compose
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.material:material-icons-extended")   // আরও আইকন
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.fragment:fragment-ktx:1.8.1")

    // Navigation / Lifecycle
    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.2")

    // Room + SQLCipher (এনক্রিপ্টেড লোকাল ডাটাবেস)
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("net.zetetic:sqlcipher-android:4.5.4@aar")
    implementation("androidx.sqlite:sqlite-ktx:2.4.0")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")

    // Firebase (ক্লাউড ব্যাকআপ)
    implementation(platform("com.google.firebase:firebase-bom:33.1.2"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")

    // Google সাইন-ইন (Credential Manager)
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")

    // অটো ব্যাকআপ (প্রতিদিন, Wi-Fi শর্তসহ)
    implementation("androidx.work:work-runtime-ktx:2.9.0")

    // ছবি দেখানো (Cloudinary/Google URL থেকে, ডিস্ক ক্যাশসহ)
    implementation("io.coil-kt:coil-compose:2.6.0")

    // ফিঙ্গারপ্রিন্ট
    implementation("androidx.biometric:biometric:1.1.0")
}
