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
dependencies {\n    testImplementation("junit:junit:4.13.2")
    api(project(":cpanel-contract"))
    api("androidx.activity:activity-ktx:1.13.0")
    api("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.10.2")
}
