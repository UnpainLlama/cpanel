plugins { id("com.android.library") }
android {
    namespace = "com.unpainllama.cpanel.shared"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        minSdk = 24
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    api(project(":cpanel-contract"))
    api("androidx.activity:activity-ktx:1.13.0")
    api("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
}
