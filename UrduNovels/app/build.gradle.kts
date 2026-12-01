import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// =====================================================================
//  APP SETTINGS  —  Play Store par publish karne se pehle yahan badlen
// =====================================================================

// Books ki list (JSON) ka online pata. Is file me apni novels add karen.
// Kitabein is GitHub repo ke "catalog" folder me rehti hain (admin panel yahin upload karta hai).
val githubOwner = "substore97"
val githubRepo = "Inaam-Qarz"
val githubBranch = (findProperty("catalogBranch") as String?) ?: "main"
val catalogUrl = "https://raw.githubusercontent.com/$githubOwner/$githubRepo/$githubBranch/catalog/books.json"

// AdMob IDs (https://admob.google.com se milenge).
// Abhi ye Google ke TEST IDs hain. Release se pehle apne asli IDs lagayen.
val admobAppId = "ca-app-pub-3940256099942544~3347511713"
val admobInterstitialId = "ca-app-pub-3940256099942544/1033173712"
val admobBannerId = "ca-app-pub-3940256099942544/9214589741"

// Google ke test IDs (debug build hamesha yehi use karti hai taake
// aap ka AdMob account testing ki wajah se ban na ho).
val testAppId = "ca-app-pub-3940256099942544~3347511713"
val testInterstitialId = "ca-app-pub-3940256099942544/1033173712"
val testBannerId = "ca-app-pub-3940256099942544/9214589741"
// =====================================================================

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}

android {
    namespace = "com.inaam.novels"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.inaam.novels"
        minSdk = 23
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        buildConfigField("String", "CATALOG_URL", "\"$catalogUrl\"")
        buildConfigField("String", "GITHUB_OWNER", "\"$githubOwner\"")
        buildConfigField("String", "GITHUB_REPO", "\"$githubRepo\"")
        buildConfigField("String", "GITHUB_BRANCH", "\"$githubBranch\"")
    }

    androidResources {
        localeFilters += listOf("en", "ur")
    }

    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            manifestPlaceholders["admobAppId"] = testAppId
            buildConfigField("String", "INTERSTITIAL_ID", "\"$testInterstitialId\"")
            buildConfigField("String", "BANNER_ID", "\"$testBannerId\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            manifestPlaceholders["admobAppId"] = admobAppId
            buildConfigField("String", "INTERSTITIAL_ID", "\"$admobInterstitialId\"")
            buildConfigField("String", "BANNER_ID", "\"$admobBannerId\"")
            if (keystorePropsFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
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

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.compose.ui:ui-tooling-preview")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.navigation:navigation-compose:2.9.6")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")

    implementation("com.google.android.gms:play-services-ads:24.9.0")
    implementation("com.google.android.ump:user-messaging-platform:3.2.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
