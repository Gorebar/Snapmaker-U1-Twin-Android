plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.gorebar.u1twin.data"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig.minSdk = 28
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":domain"))
    implementation(libs.okhttp)
    implementation(libs.serialization.json)
    implementation(libs.datastore)
    implementation(libs.koin.android)
    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
}
