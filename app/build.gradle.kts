plugins { id("com.android.application") }

android {
    namespace = "bo.caserit.nativeapp"
    compileSdk = 36
    defaultConfig {
        applicationId = "bo.caserit.nativeapp"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "1.3.0"
        testInstrumentationRunner = "android.test.InstrumentationTestRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes { release { isMinifyEnabled = false } }
    // Allows sandboxed builds to keep the development key inside the build directory.
    providers.gradleProperty("debugKeystore").orNull?.let { path ->
        signingConfigs.getByName("debug") { storeFile = file(path) }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    // Optional local Android JSON implementation for testing without Maven connectivity.
    val localJson = providers.gradleProperty("jsonTestJar")
    if (localJson.isPresent) testImplementation(files(localJson.get()))
    else testImplementation("org.json:json:20240303")
}
