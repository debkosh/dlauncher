plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Set when the signing key is missing; fails release builds only.
var missingKey: String? = null

// CI passes the version and its channel: dev builds are <next patch>-dev.<UTC minute> from
// `amarit next-version`, stable builds are the v* tag. The versionCode follows amarit's
// formula, so every dev build of a version and its release share one code.
val appVersion = (project.findProperty("appVersion") as String?) ?: "0.0.1-local"
val appChannel = (project.findProperty("appChannel") as String?) ?: "dev"
val appVersionCode = appVersion.substringBefore('-').substringBefore('+').split('.')
    .map { it.toInt() }.let { (a, b, c) -> a * 1_000_000 + b * 1_000 + c }

android {
    namespace = "app.dlauncher"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.dlauncher"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersion
        buildConfigField("String", "CHANNEL", "\"$appChannel\"")
    }

    buildFeatures {
        buildConfig = true
    }

    // Release builds are signed with the one stable key, so an installed copy upgrades in
    // place. CI passes it in DLAUNCHER_* variables; locally it comes from the kosh
    // ($KEYKOSH_ROOT/dlauncher), else .keys/ at the repository root.
    val stable: Map<String, String>? = run {
        System.getenv("DLAUNCHER_KEYSTORE")?.let { return@run System.getenv() }
        val kosh = System.getenv("KEYKOSH_ROOT")?.takeIf { it.isNotEmpty() }
        val keys = if (kosh != null) File(kosh, "dlauncher") else rootProject.file(".keys")
        val jks = File(keys, "dlauncher-release.jks")
        val env = File(keys, "secrets.env")
        val prRun = System.getenv("GITHUB_ACTIONS") == "true" && System.getenv("GITHUB_EVENT_NAME") == "pull_request"
        if (prRun) return@run null
        listOf(jks, env).firstOrNull { !it.isFile }?.let {
            missingKey = "missing signing key: $it" + if (kosh != null) " (run keykosh unlock)" else ""
            return@run null
        }
        env.readLines().map { it.trim() }.filter { "=" in it && !it.startsWith("#") }
            .associate { it.substringBefore("=") to it.substringAfter("=") } +
            ("DLAUNCHER_KEYSTORE" to jks.path)
    }
    signingConfigs {
        create("stable") {
            if (stable != null) {
                storeFile = file(stable.getValue("DLAUNCHER_KEYSTORE"))
                storePassword = stable["DLAUNCHER_KEYSTORE_PASSWORD"]
                keyAlias = stable["DLAUNCHER_KEY_ALIAS"]
                keyPassword = stable["DLAUNCHER_KEY_PASSWORD"]
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (stable != null) signingConfigs.getByName("stable")
            else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions.unitTests.isIncludeAndroidResources = true

    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/amarit/assets"))
}

tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    doFirst { missingKey?.let { throw GradleException(it) } }
}

// amarit.json is the repository file, carried into the APK so the app hardcodes nothing.
val amaritProjectFile = tasks.register<Copy>("amaritProjectFile") {
    from(rootProject.file("amarit.json"))
    into(layout.buildDirectory.dir("generated/amarit/assets"))
}
tasks.named("preBuild") { dependsOn(amaritProjectFile) }

dependencies {
    implementation("com.github.debkosh:amarit:v0.16.1") // update prompts from releases.json
    implementation("com.github.debkosh.synckosh:synckosh-android:97e0a5a") // the layout's items, and sync later
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1") // Android's own Canvas under JVM tests, for the scenes
    testImplementation("org.json:json:20240303") // the real org.json, for JSON-using code under JVM tests
}
