plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

fun readDotEnvValue(name: String): String? {
    val envFile = rootProject.file("../.env")
    if (!envFile.isFile) return null
    val line = envFile.readLines().firstOrNull { it.trimStart().startsWith("$name=") } ?: return null
    return line.substringAfter('=').trim().trim('"', '\'').takeIf { it.isNotBlank() }
}

val imeiLookupKey = providers.gradleProperty("IMEI_LOOKUP_API_KEY").orNull
    ?: providers.environmentVariable("IMEI_LOOKUP_API_KEY").orNull
    ?: readDotEnvValue("key").orEmpty()
val imeiLookupEndpoint = "https://alpha.imeicheck.com/api/free_with_key/modelBrandName?key={key}&imei={imei}&format=json"
fun String.asBuildConfigLiteral() = "\"${replace("\\", "\\\\").replace("\"", "\\\"")}\""

android {
    namespace = "com.phonedoctor.plus"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.phonedoctor.plus"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"
        vectorDrawables { useSupportLibrary = true }
        buildConfigField("String", "IMEI_LOOKUP_API_KEY", imeiLookupKey.asBuildConfigLiteral())
        buildConfigField("String", "IMEI_LOOKUP_ENDPOINT", imeiLookupEndpoint.asBuildConfigLiteral())
    }

    buildTypes {
        debug {
            manifestPlaceholders["usesCleartext"] = "true"
        }
        release {
            manifestPlaceholders["usesCleartext"] = "false"
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
    }
}

dependencies {
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    val composeBom = platform("androidx.compose:compose-bom:2026.06.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("androidx.datastore:datastore-preferences:1.3.0")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.camera:camera-core:1.7.0")
    implementation("androidx.camera:camera-camera2:1.7.0")
    implementation("androidx.camera:camera-lifecycle:1.7.0")
    implementation("androidx.camera:camera-view:1.7.0")
    implementation("androidx.biometric:biometric:1.1.0")

    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("com.google.code.gson:gson:2.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
