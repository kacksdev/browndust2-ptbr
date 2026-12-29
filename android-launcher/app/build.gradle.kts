import java.security.MessageDigest

plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
val qaBundleHash = providers.environmentVariable("BD2_ANDROID_QA_BUNDLE_SHA256").orElse("").get()
val qaBundleBytes = providers.environmentVariable("BD2_ANDROID_QA_BUNDLE_BYTES").orElse("0").get().toLong()
val qaMinify = providers.gradleProperty("bd2QaMinify").orElse("false").get().toBooleanStrict()
require(qaBundleHash.isEmpty() || (qaBundleHash.matches(Regex("[a-f0-9]{64}")) && qaBundleBytes in 1..512L*1024*1024))
android {
    namespace = "com.kacks.bd2ptbr"
    compileSdk = 36
    buildToolsVersion = "37.0.0"
    defaultConfig {
        applicationId = "com.kacks.bd2ptbr"
        minSdk = 26; targetSdk = 36
        versionCode = 20; versionName = "0.2.8"
        buildConfigField("String", "ANDROID_FEED", "\"https://raw.githubusercontent.com/kacksdev/browndust2-ptbr/main/updates/android/stable.json\"")
        buildConfigField("String", "QA_BUNDLE_SHA256", "\"\"")
        buildConfigField("long", "QA_BUNDLE_BYTES", "0L")
        buildConfigField("boolean", "OWNER_PREVIEW", "false")
        testInstrumentationRunner = "com.kacks.bd2ptbr.qa.UpgradeProbe"
    }
    buildFeatures { buildConfig = true; aidl = true }
    // The signed test APK stays separate; owner previews remain non-debuggable.
    testBuildType = if(providers.gradleProperty("bd2TestPreview").orElse("false").get().toBoolean()) "preview" else "debug"
    signingConfigs {
        create("privateRelease") {
            providers.environmentVariable("BD2_ANDROID_KEYSTORE").orNull?.let { storeFile = file(it) }
            storePassword = providers.environmentVariable("BD2_ANDROID_STORE_PASSWORD").orNull
            keyAlias = providers.environmentVariable("BD2_ANDROID_KEY_ALIAS").orNull
            keyPassword = providers.environmentVariable("BD2_ANDROID_KEY_PASSWORD").orNull
        }
        getByName("debug") {
            providers.environmentVariable("BD2_ANDROID_QA_KEYSTORE").orNull?.let {
                storeFile = file(it)
                storePassword = providers.environmentVariable("BD2_ANDROID_QA_PASSWORD").get()
                keyAlias = "bd2-qa"
                keyPassword = storePassword
            }
        }
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".qa"; versionNameSuffix = "-qa"
            isMinifyEnabled = qaMinify; isShrinkResources = qaMinify
            if (qaMinify) proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            buildConfigField("String", "QA_BUNDLE_SHA256", "\"$qaBundleHash\"")
            buildConfigField("long", "QA_BUNDLE_BYTES", "${qaBundleBytes}L")
        }
        release {
            signingConfig = signingConfigs.getByName("privateRelease")
            isMinifyEnabled = true; isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        create("preview") {
            applicationIdSuffix = ".qa"; versionNameSuffix = "-qa"
            signingConfig = signingConfigs.getByName("debug")
            isDebuggable = false; isMinifyEnabled = true; isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            buildConfigField("boolean", "OWNER_PREVIEW", "true")
            buildConfigField("String", "QA_BUNDLE_SHA256", "\"$qaBundleHash\"")
            buildConfigField("long", "QA_BUNDLE_BYTES", "${qaBundleBytes}L")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    testOptions { unitTests.isReturnDefaultValues = false }
    if (qaBundleHash.isNotEmpty()) {
        sourceSets.getByName("debug").assets.srcDir(rootProject.file(".qa-bundle-assets"))
        sourceSets.getByName("preview").assets.srcDir(rootProject.file(".qa-bundle-assets"))
    }
}
if (qaBundleHash.isNotEmpty()) {
    val validateQaBundle = tasks.register("validateQaBundle") {
        val asset = rootProject.file(".qa-bundle-assets/qa-mod.zip")
        inputs.file(asset)
        doLast {
            require(asset.isFile && asset.length() == qaBundleBytes) { "Pacote QA ausente ou tamanho divergente" }
            val md = MessageDigest.getInstance("SHA-256")
            asset.forEachBlock { block, size -> md.update(block, 0, size) }
            require(md.digest().joinToString("") { "%02x".format(it.toInt() and 255) } == qaBundleHash) { "Hash do pacote QA divergente" }
        }
    }
    tasks.matching { it.name in setOf("preDebugBuild", "prePreviewBuild") }.configureEach { dependsOn(validateQaBundle) }
}
kotlin { jvmToolchain(17) }
val validateShizukuInstaller = tasks.register("validateShizukuInstaller") {
    val apk = file("src/main/assets/dependencies/shizuku-v13.6.0.apk")
    inputs.file(apk)
    doLast {
        require(apk.isFile && apk.length() == 2571773L) { "Instalador oficial do Shizuku ausente ou alterado" }
        val digest = MessageDigest.getInstance("SHA-256")
        apk.forEachBlock { block, size -> digest.update(block, 0, size) }
        require(digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) } ==
            "6e273ab0e991c4e79bc8b1bbb9b9dd739ccac1a8712a541a214078886b7b790f") { "APK oficial do Shizuku divergente" }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(validateShizukuInstaller) }
dependencies {
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
}
