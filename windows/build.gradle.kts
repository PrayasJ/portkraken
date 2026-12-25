plugins {
    alias(libs.plugins.android.library)
}

// The engine that runs Windows games: Winlator's X server, input and Wine setup (LGPL-2.1, see LICENSE
// and NOTICE.md). Its native libraries and Wine itself are not in the app: tools/engine-pack.sh builds
// them into a pack that is downloaded with the first PC game.
android {
    namespace = "com.winlator"
    compileSdk = 35
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { abortOnError = false }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.preference:preference:1.2.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.lifecycle:lifecycle-process:2.9.1")
    implementation("org.apache.commons:commons-compress:1.28.0")
    implementation(libs.xz)
    compileOnly(libs.zstd)
}
