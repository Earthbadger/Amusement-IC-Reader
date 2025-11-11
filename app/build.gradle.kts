plugins {
    alias(libs.plugins.android.application) // This alias seems to be working
    id("org.jetbrains.kotlin.android")      // Corrected line
}
android {
    namespace = "com.example.amusementcardreader"
    compileSdk = 36// << Make sure this matches your package name!
    // Or your current target SDK

    defaultConfig {
        applicationId = "com.example.amusementcardreader" // << Make sure this matches your package name!
        minSdk = 23
        targetSdk = 34 // Or your current target SDK
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions {
        jvmTarget = "1.8"
    }
    // If you are using View Binding (optional, but good practice usually)
    // buildFeatures {
    //    viewBinding = true
    // }
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity) // If not already present
    implementation(libs.androidx.constraintlayout) // If you use ConstraintLayout|
    implementation("com.google.android.material:material:1.12.0") // Use the latest version

    // Retrofit for network requests
    implementation("com.squareup.retrofit2:retrofit:2.9.0")
    implementation("com.squareup.retrofit2:converter-gson:2.9.0") // Gson converter

    // OkHttp Logging Interceptor
    implementation("com.squareup.okhttp3:logging-interceptor:4.11.0") // Check for latest 4.x version

    // Kotlin Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3") // Check for latest stable
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")  // Check for latest stable


    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
