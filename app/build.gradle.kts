import groovy.json.JsonSlurper

val versionFile = rootProject.file("version.json")
val parsedVersion = if (versionFile.exists()) {
    @Suppress("UNCHECKED_CAST")
    JsonSlurper().parseText(versionFile.readText()) as Map<String, Any>
} else {
    mapOf("version_code" to 1, "version_name" to "1.0.0")
}

// `version.json` is the source of truth, and a release bumps it. A feature branch built before that
// bump would carry the older code and Android refuses it as a downgrade, so CI may pass a floor: the
// branch APK takes the release's code (installable over it), and the next release, bumped again, takes
// it back. Nothing here changes the name or the release behaviour.
val versionCodeFloor = (project.findProperty("versionCodeFloor") as String?)?.toIntOrNull()
val appSourceVersionCode = (parsedVersion["version_code"] as? Number)?.toInt() ?: 1

// `version.json` can describe two channels: the stable release at the top level and an optional
// "beta" block (version_code, version_name like 1.5.0-beta.1, changelog). A build takes the newer of
// the two by version_code, exactly like the app does when checking for updates, and IS_BETA records
// which one this APK got. IS_BETA is what locks the update channel on Beta; a stable APK can switch
// it off. The app itself never sees this flag for an install that was not built from a beta block.
@Suppress("UNCHECKED_CAST")
val betaBlock = parsedVersion["beta"] as? Map<String, Any>
val betaVersionCode = (betaBlock?.get("version_code") as? Number)?.toInt() ?: 0
val betaVersionName = (betaBlock?.get("version_name") as? String).orEmpty()
val isBetaBuild = betaVersionCode > appSourceVersionCode &&
    Regex("""\d+\.\d+\.\d+-beta\.[1-9]\d*""").matches(betaVersionName)
val releaseVersionCode = if (isBetaBuild) betaVersionCode else appSourceVersionCode
val appVersionCode = maxOf(releaseVersionCode, versionCodeFloor ?: 0)
val appVersionName = if (isBetaBuild) betaVersionName else ((parsedVersion["version_name"] as? String) ?: "1.0.0")

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.wire)
}

android {
    namespace = "com.example.gemini"
    compileSdk = 36
    defaultConfig {
        applicationId = "ro.antigem"
        minSdk = 24
        targetSdk = 28
        versionCode = appVersionCode
        versionName = appVersionName
        // The code version.json declares for this build's release (the newer of stable and beta),
        // before the installability floor. The updater compares the published version against THIS
        // one: a branch build floored to the release's code would otherwise be told it is already
        // current.
        buildConfigField("int", "SOURCE_VERSION_CODE", releaseVersionCode.toString())
        // True when this APK was built from the "beta" block of version.json (newer than the stable
        // release). The update channel is locked on Beta for such a build.
        buildConfigField("boolean", "IS_BETA", isBetaBuild.toString())
        // Only arm64 runs AntiGem (its glibc, proot and IDE bridge are arm64): leave the other ABIs' copies of
        // dependency libraries out of the APK
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        create("release") {
            storeFile = file("release.jks")
            storePassword = "123456"
            keyAlias = "antigem"
            keyPassword = "123456"
        }
    }

    flavorDimensions += "mode"
    productFlavors {
        // Local ports differ per app so ro.antigem, upstream ai.antigem and com.termux can be installed side by
        // side. Upstream holds 1236/1237/8767 and the termux flavour 1234/1235/8765, so this one takes the next
        // block: 1246/1247/8777.
        create("standard") {
            dimension = "mode"
            applicationId = "ro.antigem"
            buildConfigField("int", "BRIDGE_PORT", "1246")
            buildConfigField("int", "HUB_PORT", "1247")
            buildConfigField("int", "BROWSER_MCP_PORT", "8777")
            buildConfigField("boolean", "IS_SHARED_USER_ID", "false")
        }
        create("termux") {
            dimension = "mode"
            applicationId = "com.termux"
            buildConfigField("int", "BRIDGE_PORT", "1234")
            buildConfigField("int", "HUB_PORT", "1235")
            buildConfigField("int", "BROWSER_MCP_PORT", "8765")
            buildConfigField("boolean", "IS_SHARED_USER_ID", "false")
        }
        create("termuxShared") {
            dimension = "mode"
            applicationId = "com.termux"
            buildConfigField("int", "BRIDGE_PORT", "1234")
            buildConfigField("int", "HUB_PORT", "1235")
            buildConfigField("int", "BROWSER_MCP_PORT", "8765")
            buildConfigField("boolean", "IS_SHARED_USER_ID", "true")
        }
    }

    buildTypes {
        debug {
            // CI restores app/release.jks from a secret. Signing debug with the same stable key
            // means debug and release builds can update each other without uninstalling.
            if (file("release.jks").exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    base {
        archivesName.set("antiGem")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
        disable += "ExpiredTargetSdkVersion"
    }

    buildFeatures {
      compose = true
      aidl = false
      buildConfig = true
      shaders = false
    }

    androidResources {
        noCompress += listOf("gz", "tgz", "tar.gz", "tar", "xz")
    }

    packaging {
      resources {
        excludes += "/META-INF/{AL2.0,LGPL2.1}"
        excludes += "*.xsd"
        excludes += "**/*.xsd"
        excludes += "META-INF/INDEX.LIST"
        excludes += "META-INF/io.netty.versions.properties"
        excludes += "META-INF/DEPENDENCIES"
        excludes += "META-INF/LICENSE*"
        excludes += "META-INF/NOTICE*"
        // jcodings (pulled in by the editor's TextMate highlighting through joni) ships character-set converters
        // (Big5, EUC-JP, GBK…, 1.1 MB) that regex matching never uses; its Unicode tables (tables/CR_*) stay
        excludes += "tables/Transcoder_*"
      }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)
  implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
  implementation("androidx.work:work-runtime-ktx:2.10.0")

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.extended)
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Networking and Serialization
  implementation(libs.okhttp)
  implementation(libs.okhttp.sse)
  implementation(libs.androidx.webkit)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.androidx.datastore.preferences)
  implementation("com.telemetrydeck:kotlin-sdk:6.0.1")

  // Image Loading (Coil for Markdown Images and IDE Asset Viewer)
  implementation("io.coil-kt:coil-compose:2.7.0")
  implementation("io.coil-kt:coil-svg:2.7.0")

  // Native Android JLaTeXMath / LaTeX Renderer (Pure Android Canvas, Zero WebViews)
  implementation("io.noties.markwon:ext-latex:4.6.2")
  implementation("ru.noties:jlatexmath-android:0.2.0")

  // Pure Java/Kotlin SSH Client (Persistent Termux SSH connection pool)
  implementation("com.github.mwiede:jsch:0.2.20")
  implementation("org.bouncycastle:bcprov-jdk18on:1.78.1")

  // HTML Parser & Web Content Scraper (Free Web Search & Webpage Reader)
  implementation("org.jsoup:jsoup:1.18.3")

  // Sora Editor (Industry standard Android Code Editor)
  implementation("io.github.Rosemoe.sora-editor:editor:0.23.6")
  implementation("io.github.Rosemoe.sora-editor:language-textmate:0.23.6")
  implementation("io.github.Rosemoe.sora-editor:language-java:0.23.6")

  // Archive and Compression Utilities (Supports tar, xz, ar, deb extraction)
  implementation("org.apache.commons:commons-compress:1.26.1")
  implementation("org.tukaani:xz:1.9")

  // Termux Terminal Emulator with Native PTY Support (Terminal View is compiled from source)
  implementation("com.github.termux.termux-app:terminal-emulator:v0.118.1")
  implementation("com.google.guava:listenablefuture:1.0")

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // Wire Protobuf & gRPC runtime
  implementation(libs.wire.runtime)
  implementation(libs.wire.grpc.client)

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)
}

configurations.all {
  resolutionStrategy {
    force("com.squareup.okhttp3:okhttp:4.12.0")
    force("com.squareup.okhttp3:okhttp-android:4.12.0")
  }
}

wire {
  sourcePath {
    srcDir("src/main/proto")
  }
  kotlin {
    rpcRole = "client"
    rpcCallStyle = "suspending"
  }
}

// The bridge is built into build/ and shipped xz-compressed (13 MB -> 3.8 MB in the APK); the app unpacks it into the
// terminal's bin/ (LocalServerManager). Preset 6 compresses as well as -9e here, with an 8 MB dictionary, so unpacking
// needs little memory.
val agyIdeBridgeRaw = layout.buildDirectory.file("intermediates/agyIdeBridge/agy_ide_bridge")
val buildAgyIdeBridge = tasks.register<Exec>("buildAgyIdeBridge") {
  val bridgeSourceDir = layout.projectDirectory.dir("../agy_ide_bridge")
  val rawFile = agyIdeBridgeRaw.get().asFile

  doFirst {
    rawFile.parentFile.mkdirs()
  }

  workingDir = bridgeSourceDir.asFile
  environment("GOOS", "android")
  environment("GOARCH", "arm64")
  environment("CGO_ENABLED", "0")
  commandLine("go", "build", "-ldflags=-s -w", "-o", rawFile.absolutePath, "main.go")
}

val compressAgyIdeBridge = tasks.register<Exec>("compressAgyIdeBridge") {
  dependsOn(buildAgyIdeBridge)
  val binDir = layout.projectDirectory.dir("src/main/assets/bin").asFile
  val rawFile = agyIdeBridgeRaw.get().asFile

  doFirst {
    binDir.mkdirs()
    // the APK ships only the .xz: an uncompressed copy left here by an older build would be packaged too
    // (build-standard.yml has to be pointed at build/intermediates/agyIdeBridge to keep publishing the binary)
    File(binDir, "agy_ide_bridge").delete()
  }

  commandLine("sh", "-c", "xz -6 -T1 -c \"$1\" > \"$2\"", "sh", rawFile.absolutePath, File(binDir, "agy_ide_bridge.xz").absolutePath)
}

val copyScriptsToAssets = tasks.register<Copy>("copyScriptsToAssets") {
  from(layout.projectDirectory.file("../scripts/backup_bootstrap.sh")) {
    rename { "backup_bootstrap" }
  }
  from(layout.projectDirectory.file("../scripts/backup_chats.sh")) {
    rename { "backup_chats" }
  }
  from(layout.projectDirectory.file("../scripts/restore_chats.sh")) {
    rename { "restore_chats" }
  }
  from(layout.projectDirectory.file("../scripts/backup_projects.sh")) {
    rename { "backup_projects" }
  }
  from(layout.projectDirectory.file("../scripts/restore_projects.sh")) {
    rename { "restore_projects" }
  }
  from(layout.projectDirectory.file("../scripts/backup_proot_ubuntu.sh")) {
    rename { "backup_proot_ubuntu" }
  }
  from(layout.projectDirectory.file("../scripts/git_clone.sh")) {
    rename { "git_clone" }
  }
  into(layout.projectDirectory.dir("src/main/assets/bin"))
}

tasks.named("preBuild") {
  dependsOn(compressAgyIdeBridge, copyScriptsToAssets)
}




// Bundle built-in extensions. The app-owned runtime lives in src/main/assets/browser-runtime.
val bundleBrowserExtensions by tasks.registering(Sync::class) {
    from(rootProject.file("extensions")) {
        exclude("**/test/**", "**/node_modules/**", "**/.storage/**", "**/.antigem-state/**")
    }
    into(layout.buildDirectory.dir("generated/browserExtensionAssets/browser-extensions"))
}
android.sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/browserExtensionAssets").get().asFile)
tasks.named("preBuild").configure { dependsOn(bundleBrowserExtensions) }

// Documentation is served by the developer MCP; models do not need the app source tree.
val bundleExtensionDocs by tasks.registering(Sync::class) {
    from(rootProject.file("extension_docs"))
    into(layout.buildDirectory.dir("generated/extensionDocAssets/extension-docs"))
}
android.sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/extensionDocAssets").get().asFile)
tasks.named("preBuild").configure { dependsOn(bundleExtensionDocs) }

// The harness plugins ship from their own directories, not copies: each bundle in `dsh-plugins/` is one a harness can
// install by hand, and the app copies exactly those files into the profile it boots (see DshPluginInstaller).
val dshPluginBundles = listOf("dsh-antigem", "dsh-full-persistent-preset")
val bundleDshPlugins by tasks.registering(Sync::class) {
    dshPluginBundles.forEach { name ->
        from(rootProject.file("dsh-plugins/$name")) {
            into(name)
            exclude("**/node_modules/**", "**/.storage/**")
        }
    }
    into(layout.buildDirectory.dir("generated/dshPluginAssets"))
}
android.sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/dshPluginAssets").get().asFile)
tasks.named("preBuild").configure { dependsOn(bundleDshPlugins) }
