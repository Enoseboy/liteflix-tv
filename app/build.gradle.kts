plugins {
    id("com.android.application")
}

// TV Release supplies four secrets at build time. Never fall back to a debug signature for release.
val signingNames = listOf("TV_KEYSTORE_FILE", "TV_KEYSTORE_PASSWORD", "TV_KEY_ALIAS", "TV_KEY_PASSWORD")
val tvSigning = signingNames.map { providers.environmentVariable(it) }
val hasSigning = tvSigning.all { !it.orNull.isNullOrEmpty() }
val validateTvSigning = tasks.register("validateTvSigning") {
    doLast {
        check(hasSigning) { "Missing TV release signing environment. Use assembleDebug for local testing." }
    }
}
// Only the opt-in CPU emulator build is offered a longer startup watchdog.
val tvSoftwareDiagnostics = providers.gradleProperty("tvSoftwareDiagnostics").orNull == "true"
android {
    namespace = "app.liteflix.tv"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "app.liteflix.tv"
        minSdk = 23
        targetSdk = 34
        testInstrumentationRunner = "app.liteflix.tv.SmokeRunner"
        versionCode = 10000
        versionName = "1.0.0"
    }
    signingConfigs {
        if (hasSigning) {
            create("tvRelease") {
                storeFile = file(tvSigning[0].get())
                storePassword = tvSigning[1].get()
                keyAlias = tvSigning[2].get()
                keyPassword = tvSigning[3].get()
            }
        }
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = if (tvSoftwareDiagnostics) "-cpu-diag" else "-debug"
            buildConfigField("boolean", "TV_SOFTWARE_DIAGNOSTICS", tvSoftwareDiagnostics.toString())
            resValue("string", "app_name", if (tvSoftwareDiagnostics) "LiteFlix TV 模拟器诊断" else "LiteFlix TV 开发版")
        }
        release {
            isDebuggable = false
            buildConfigField("boolean", "TV_SOFTWARE_DIAGNOSTICS", "false")
            isMinifyEnabled = false
            resValue("string", "app_name", "LiteFlix TV")
            if (hasSigning) signingConfig = signingConfigs.getByName("tvRelease")
        }
    }
    buildFeatures { buildConfig = true; resValues = true }
    androidResources { noCompress += listOf("mp4", "m3u8", "ts", "vtt") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(validateTvSigning) }

configurations.configureEach {
    if (name == "debugCompileClasspath" || name == "debugRuntimeClasspath" ||
            name == "debugUnitTestRuntimeClasspath" || name == "debugUnitTestCompileClasspath" ||
            name == "releaseCompileClasspath" || name == "releaseRuntimeClasspath") {
        resolutionStrategy.activateDependencyLocking()
    }
}

dependencies {
    compileOnly("androidx.annotation:annotation:1.6.0")
    val media3 = "1.11.1"
    implementation("androidx.media3:media3-exoplayer:" + media3)
    implementation("androidx.media3:media3-exoplayer-hls:" + media3)
    implementation("androidx.media3:media3-ui:" + media3)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
