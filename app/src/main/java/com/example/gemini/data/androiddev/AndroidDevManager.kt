package com.example.gemini.data.androiddev

import android.content.Context
import android.os.PowerManager
import android.system.Os
import android.system.OsConstants
import android.util.Log
import com.example.gemini.BuildConfig
import com.example.gemini.data.local.LocalEnvironmentManager
import com.example.gemini.ui.browser.BrowserExtensionManager
import com.example.gemini.ui.browser.PluginRepositories
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Settings → Android Development: sets up what agents (and the user) need to build Android apps on the phone:
 * Kotlin / Java / Jetpack Compose with Gradle, Flutter and React Native, inside this app's own Ubuntu container
 * (entered with proot). It is the same container the DeepSeek Harness runs in, so Java 21 and Node.js are shared.
 *
 * Nothing ships in the APK: the setup scripts live in the antigem_plugins repository
 * (android-dev/skills/android-dev/scripts) and are downloaded into /opt/antigem/share/antigem-android inside the
 * container when needed. Every install step runs `android-setup.sh <step>` with ANTIGEM_RUNTIME=chroot, the same
 * script the Android Development skill tells agents to run. Agents build with the `adev` command and create
 * projects with `adev-new`.
 */
object AndroidDevManager {
    private const val TAG = "AndroidDevManager"
    private const val PREFS = "android_dev_settings"

    /** Where the setup files and the skill plugin come from (owner/repo@branch). */
    const val DEFAULT_SOURCE = "Santoshkurmi/antigem_plugins@main"
    private const val SCRIPTS_PATH = "android-dev/skills/android-dev/scripts"
    const val PLUGIN_ID = "android-dev"
    const val CONTAINER = "ubuntu"
    /** Where the setup files sit inside the container. */
    private const val GUEST_SHARE = "/opt/antigem/share/antigem-android"
    /** Where the test builds (and, by default, agents' new projects) go, under the Termux home. */
    const val PROJECTS_DIR = "AndroidProjects"

    private const val JAVA_HOME = "usr/lib/jvm/java-21-openjdk-arm64"
    private const val SDK = "opt/antigem/android-sdk"
    private const val TOOLS = "opt/antigem/tools"
    private const val PLATFORM = "android-36"

    /** What the user wants to build; each needs some [Component]s. */
    enum class Framework(val key: String, val label: String, val description: String, val size: String) {
        KOTLIN("compose", "Kotlin / Java · Jetpack Compose", "Native Android apps with Gradle: Kotlin or Java, Jetpack Compose or XML views. Flutter and React Native need this too. Apps are built for this phone (arm64-v8a only).", "≈1.2 GB with Gradle's first downloads"),
        FLUTTER("flutter", "Flutter", "Dart apps with Flutter (stable channel), debug and release builds.", "+≈1.6 GB"),
        REACT_NATIVE("rn", "React Native", "JavaScript / TypeScript apps with the React Native CLI. Needs Node.js and the NDK (React Native compiles C++); npm downloads the rest per project.", "+≈1.8 GB, ≈400 MB per project")
    }

    /**
     * One part of the setup, installed by `android-setup.sh <step>`. [needs] are installed first when missing.
     * [size] is the approximate disk use.
     */
    enum class Component(val step: String, val label: String, val description: String, val size: String) {
        CONTAINER("container", "Ubuntu container", "The Ubuntu this app already runs, entered with proot. The tools go inside it, next to the harness and the agent CLIs.", "≈150 MB"),
        BASE("base", "Base tools", "curl, git, zip, unzip, xz, Python and binutils in Ubuntu. Flutter, the SDK download and stripping .so files need them.", "≈70 MB"),
        JAVA("java", "Java 21", "OpenJDK 21, headless. Gradle and the Android SDK tools run on it (shared with REA).", "≈290 MB"),
        SDK("sdk", "Android SDK", "Command-line tools, the Android 16 (API 36) platform and build-tools 36, Termux's arm64 aapt2 (Google's is x86_64 only) and Gradle settings that suit the phone.", "≈500 MB"),
        LAUNCHER("launcher", "adev commands", "adev runs a command in the container with every tool on PATH (adev ./gradlew assembleDebug); adev-new creates a working hello-world project.", "<1 MB"),
        FLUTTER("flutter", "Flutter", "Flutter stable, cloned from GitHub, and its Android engine files. Install again to update it.", "≈1.5 GB"),
        FLUTTER_RELEASE("flutter-release", "Flutter release builds", "Flutter's release compiler (gen_snapshot) only exists for x86-64 PCs. This runs it through qemu (Termux) with Ubuntu's x86-64 C library, so flutter build apk --release works; each release build takes a few minutes longer. Debug builds do not need it.", "≈110 MB"),
        NODE("node", "Node.js 24", "Installed with nvm (the same Node.js REA uses). React Native and Expo run on it.", "≈240 MB"),
        NDK("ndk", "C/C++ (NDK)", "The Android NDK and CMake for C/C++ code: React Native's new architecture, apps and plugins with CMake. Google builds them for x86-64 PCs only, so their programs are swapped for Ubuntu's arm64 LLVM, CMake and Ninja.", "≈1.5 GB"),
        ADB("adb", "adb", "adb in the terminal, to install and debug the apps you build on this phone. Connect it in ADB Connect.", "≈10 MB");

        val needs: List<Component>
            get() = when (this) {
                CONTAINER, ADB -> emptyList()
                BASE, JAVA -> listOf(CONTAINER)
                SDK -> listOf(CONTAINER, BASE, JAVA)
                LAUNCHER -> listOf(CONTAINER)
                FLUTTER -> listOf(CONTAINER, BASE, JAVA, SDK, LAUNCHER)
                FLUTTER_RELEASE -> listOf(CONTAINER, BASE, JAVA, SDK, LAUNCHER, FLUTTER)
                NODE -> listOf(CONTAINER, BASE)
                NDK -> listOf(CONTAINER, BASE, JAVA, SDK)
            }
    }

    /** The parts each framework needs. */
    fun componentsFor(framework: Framework): List<Component> = when (framework) {
        Framework.KOTLIN -> listOf(Component.CONTAINER, Component.BASE, Component.JAVA, Component.SDK, Component.LAUNCHER)
        Framework.FLUTTER -> componentsFor(Framework.KOTLIN) + Component.FLUTTER + Component.FLUTTER_RELEASE
        Framework.REACT_NATIVE -> componentsFor(Framework.KOTLIN) + Component.NODE + Component.NDK
    }

    data class State(
        val ready: Boolean = false,
        val termuxBuild: Boolean = true,
        val bootstrapInstalled: Boolean = false,
        val source: String = DEFAULT_SOURCE,
        /** Version of the downloaded setup files, null when not downloaded. */
        val filesVersion: String? = null,
        /** Newer setup files seen in the source, or null. */
        val filesUpdate: String? = null,
        val installed: Set<Component> = emptySet(),
        val containerName: String? = null,
        val flutterVersion: String? = null,
        val nodeVersion: String? = null,
        val platforms: List<String> = emptyList(),
        /** What is running (a [Component] step, "files", "batch", "doctor", "test-<framework>", "plugin", "uninstall"…). */
        val task: String? = null,
        val installing: Component? = null,
        val batch: List<Component> = emptyList(),
        val batchIndex: Int = 0,
        val progress: String? = null,
        val log: List<String> = emptyList(),
        val logTask: String? = null,
        val message: String? = null,
        val isError: Boolean = false,
        /** APKs the test builds made, by framework key. */
        val testApks: Map<String, String> = emptyMap(),
        val pluginInstalled: Boolean = false,
        val pluginVersion: String? = null,
        /** Processes running inside the container right now (gradle, the harness, a build). */
        val containerProcesses: Int = 0
    ) {
        val filesReady: Boolean get() = filesVersion != null
        val busy: Boolean get() = task != null
        fun ready(framework: Framework): Boolean = componentsFor(framework).all { it in installed }
        val anyReady: Boolean get() = Framework.entries.any { ready(it) }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private lateinit var appContext: Context
    private var job: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    }

    private val prefs get() = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---------------- paths ----------------

    private val prefix get() = LocalEnvironmentManager.getPrefixDir(appContext)
    private val ubuntu get() = LocalEnvironmentManager.getUbuntuRootDir(appContext)
    private val home get() = File(ubuntu, "root")
    private val binDir get() = File(ubuntu, "usr/local/bin")

    /**
     * What removing one part does inside the container. The setup script only knows a global uninstall, and
     * deleting the whole Ubuntu would take the agents down with it, so each part is removed on its own.
     * Projects are never touched.
     */
    private fun removalCommand(c: Component): String? = when (c) {
        Component.CONTAINER -> null
        Component.BASE -> "apt-get remove -y -q git zip unzip xz-utils binutils python3 curl; apt-get autoremove -y -q"
        Component.JAVA -> "apt-get remove -y -q openjdk-21-jdk-headless; apt-get autoremove -y -q"
        Component.SDK -> "rm -rf /opt/antigem/android-sdk /root/.gradle/caches /root/.gradle/wrapper /root/.gradle/daemon; true"
        Component.LAUNCHER -> "rm -f /usr/local/bin/adev /usr/local/bin/adev-new /opt/antigem/share/antigem-android/adev-new; true"
        Component.FLUTTER, Component.FLUTTER_RELEASE ->
            "rm -rf /opt/antigem/tools/flutter /opt/antigem/tools/adev-bin /root/.pub-cache /root/.flutter /root/.dart-tool /root/.config/flutter; true"
        Component.NODE -> "rm -rf /opt/antigem/tools/node /opt/antigem/nvm; true"
        Component.NDK -> "rm -rf /opt/antigem/android-sdk/ndk /opt/antigem/android-sdk/ndk-* /opt/antigem/android-sdk/ndk-arm64.txt; true"
        Component.ADB -> "apt-get remove -y -q adb; apt-get autoremove -y -q"
    }

    /** True when this part can be removed on its own (the container itself is the whole Ubuntu). */
    fun removable(c: Component): Boolean = removalCommand(c) != null

    /** Removes one installed part; the parts it is needed by stay installed but stop working until it returns. */
    fun uninstall(c: Component) {
        val command = removalCommand(c) ?: run {
            report("${c.label} is the container itself: stop or delete it instead of removing it.", isError = true)
            return
        }
        runTask("remove-${c.step}") {
            appendLog("$ removing ${c.label}")
            _state.update { it.copy(installing = c, progress = "Removing ${c.label}…") }
            val result = LocalEnvironmentManager.executeCommand(
                command, appContext, timeoutSeconds = 900,
                customEnv = mapOf("DEBIAN_FRONTEND" to "noninteractive"),
                onOutputLine = { line -> if (line.isNotBlank()) appendLog(line.trimEnd()) },
            )
            if (result.exitCode != 0) {
                report("${c.label} could not be removed (exit ${result.exitCode}). Check the log.", isError = true)
            } else {
                report("${c.label} removed. Your projects are untouched.")
            }
            refreshNow()
        }
    }

    /**
     * PIDs of the processes living inside the container, i.e. every process this app started.
     *
     * Matching the rootfs path in the command line missed the ones bash re-executes for the setup script and the
     * turns that kept spinning at a full core each after their work was done: those belong to the app's uid all the
     * same, so the uid is what decides.
     */
    private fun containerProcesses(): List<Int> {
        val uid = android.os.Process.myUid()
        val mine = android.os.Process.myPid()
        return runCatching {
            File("/proc").list()?.mapNotNull { it.toIntOrNull() }
                ?.filter { it != mine }
                ?.filter { pid ->
                    runCatching {
                        // /proc/<pid>/status carries the owner of the process; the command line is not readable for
                        // everything a shell spawns.
                        File("/proc/$pid/status").useLines { lines ->
                            lines.firstOrNull { it.startsWith("Uid:") }
                                ?.removePrefix("Uid:")?.trim()?.substringBefore(' ')?.toIntOrNull() == uid
                        }
                    }.getOrDefault(false)
                }.orEmpty()
        }.getOrDefault(emptyList())
    }

    /**
     * Stops everything running inside the container: a Gradle build, a live harness process, a shell.
     * The files stay; the next command starts the container again on its own. This is what keeps the phone
     * from burning battery on a process nobody is waiting for.
     */
    fun stopContainer() {
        val victims = containerProcesses()
        if (victims.isEmpty()) {
            Log.i(TAG, "stop: nothing runs inside the container")
            report("Nothing is running in the container.")
            _state.update { it.copy(containerProcesses = 0) }
            return
        }
        // The screens that watch the guest restart it the moment it disappears (the harness web page revives
        // `dsh web`), which made a stop look like it did nothing. Marking the stop first keeps them down.
        com.example.gemini.data.local.ContainerHold.markStopped()
        runCatching { com.example.gemini.data.agent.dsh.DshWebServer.stopNow("the container was stopped deliberately") }
        Log.i(TAG, "stop: ${victims.size} guest process(es): ${victims.joinToString()}")
        victims.forEach { pid -> runCatching { android.os.Process.sendSignal(pid, 15) } }
        scope.launch {
            // A build or a proot supervisor ignores SIGTERM while it holds its children, so a survivor is killed.
            delay(2_500)
            val left = victims.filter { File("/proc/$it").exists() }
            left.forEach { pid -> runCatching { android.os.Process.sendSignal(pid, 9) } }
            delay(700)
            val stillThere = victims.filter { File("/proc/$it").exists() }
            Log.i(TAG, "stop: killed ${left.size} survivor(s); still present: ${stillThere.joinToString()}")
            val remaining = containerProcesses()
            Log.i(TAG, "stop: ${remaining.size} guest process(es) left: ${remaining.joinToString()}")
            refreshNow()
            if (remaining.isNotEmpty()) {
                report("Stopped ${victims.size - remaining.size} of ${victims.size}; ${remaining.size} could not be stopped.", isError = true)
            }
        }
        report("Stopped ${victims.size} container process${if (victims.size == 1) "" else "es"}. The files stay; the next command starts it again.")
        _state.update { it.copy(containerProcesses = 0) }
    }

    /** A command of the container: the app's own commands live in /usr/local/bin, Ubuntu's in /usr/bin. */
    private fun guestBin(name: String): File? =
        File(ubuntu, "usr/local/bin/$name").takeIf { it.exists() } ?: File(ubuntu, "usr/bin/$name").takeIf { it.exists() }
    // The setup files live outside the rootfs: installing or repairing the container empties files/ubuntu,
    // which used to take the scripts with it. Before every step they are copied back in.
    private val shareDir get() = File(appContext.filesDir, "share/antigem-android")
    private val guestShare get() = File(ubuntu, GUEST_SHARE.removePrefix("/"))
    private val pidFile get() = File(guestShare, ".task.pid")
    // The setup script's chroot mode lays the tools out under /opt/antigem in the Ubuntu itself, which is
    // exactly what this app already has: one container, entered with proot, no Termux and no proot-distro.
    private fun rootfs() = ubuntu
    val setupScriptPath: String get() = File(shareDir, "android-setup.sh").absolutePath
    val projectsPath: String get() = File(home, PROJECTS_DIR).absolutePath

    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        _state.update { it.copy(source = prefs.getString("source", null) ?: DEFAULT_SOURCE) }
    }

    fun clearMessage() = _state.update { it.copy(message = null, isError = false) }

    private fun report(message: String, isError: Boolean = false) = _state.update { it.copy(message = message, isError = isError) }

    // ---------------- state ----------------

    /** Re-reads what is installed and the setup files: only files, cheap enough to poll. */
    fun refresh() = scope.launch { refreshNow() }

    private fun refreshNow() {
        val ctx = appContext
        val root = rootfs()
        val sdk = File(root, SDK)
        val installed = buildSet {
            if (File(root, "usr/bin/apt-get").exists()) add(Component.CONTAINER)
            if (File(root, "usr/bin/git").exists() && File(root, "usr/bin/zip").exists() && File(root, "usr/bin/objcopy").exists()) add(Component.BASE)
            if (File(root, "$JAVA_HOME/bin/javac").exists()) add(Component.JAVA)
            // Ubuntu keeps the tools in /usr/bin while the setup script puts its own commands in /usr/local/bin:
            // checking only the second one made an installed SDK, Flutter release build and adb look missing.
            if (File(sdk, "cmdline-tools/latest/lib/sdkmanager-classpath.jar").exists() && File(sdk, "platforms/$PLATFORM").isDirectory &&
                guestBin("aapt2") != null) add(Component.SDK)
            if (guestBin("adev") != null && File(guestShare, "adev-new").exists()) add(Component.LAUNCHER)
            if (File(root, "$TOOLS/flutter/bin/cache/dart-sdk/bin/dart").exists()) add(Component.FLUTTER)
            if (File(root, "$TOOLS/flutter/bin/cache/artifacts/engine/android-arm64-release/linux-arm64/gen_snapshot").exists() &&
                guestBin("qemu-x86_64") != null) add(Component.FLUTTER_RELEASE)
            if (File(root, "$TOOLS/node/bin/node").exists()) add(Component.NODE)
            if (File(sdk, "ndk-arm64.txt").exists() && File(root, "usr/bin/cmake").exists()) add(Component.NDK)
            if (guestBin("adb") != null) add(Component.ADB)
        }
        val flutterVersion = runCatching {
            JSONObject(File(root, "$TOOLS/flutter/bin/cache/flutter.version.json").readText()).optString("frameworkVersion").ifBlank { null }
        }.getOrNull()
        val nodeVersion = runCatching { File(root, "$TOOLS/node").canonicalFile.name }.getOrNull()?.takeIf { it.startsWith("v") }
        val filesVersion = runCatching { JSONObject(File(shareDir, "files.json").readText()).optString("version").ifBlank { null } }
            .getOrNull()?.takeIf { File(shareDir, "android-setup.sh").exists() }
        val testApks = Framework.entries.mapNotNull { f -> testApk(f)?.takeIf { File(it).exists() }?.let { f.key to it } }.toMap()
        val plugin = BrowserExtensionManager.instance.extensions.firstOrNull { it.id == PLUGIN_ID }
        _state.update {
            it.copy(
                ready = true,
                termuxBuild = LocalEnvironmentManager.isUbuntuInstalled(ctx),
                bootstrapInstalled = LocalEnvironmentManager.isUbuntuInstalled(ctx),
                filesVersion = filesVersion,
                filesUpdate = it.filesUpdate?.takeIf { v -> v != filesVersion },
                installed = installed,
                containerProcesses = containerProcesses().size,
                containerName = runCatching {
                    File(root, "etc/os-release").readLines().firstOrNull { l -> l.startsWith("PRETTY_NAME=") }
                        ?.substringAfter('=')?.trim('"')
                }.getOrNull(),
                flutterVersion = flutterVersion,
                nodeVersion = nodeVersion,
                platforms = File(sdk, "platforms").list()?.sorted().orEmpty(),
                testApks = testApks,
                pluginInstalled = plugin != null,
                pluginVersion = plugin?.version
            )
        }
    }

    /** Where `android-setup.sh test <framework>` leaves the APK. */
    fun testApk(framework: Framework): String? {
        val dir = File(home, "$PROJECTS_DIR/hello-${framework.key}")
        return when (framework) {
            Framework.KOTLIN -> File(dir, "app/build/outputs/apk/debug/app-debug.apk")
            Framework.FLUTTER -> File(dir, "build/app/outputs/flutter-apk/app-debug.apk")
            Framework.REACT_NATIVE -> File(dir, "android/app/build/outputs/apk/debug/app-debug.apk")
        }.absolutePath
    }

    // ---------------- setup files (downloaded, never bundled) ----------------

    fun setSource(source: String) {
        val value = source.trim().ifBlank { DEFAULT_SOURCE }
        val parsed = PluginRepositories.parse(value)
        val label = if (parsed.ref.isBlank()) "${parsed.slug}@main" else parsed.label
        prefs.edit().putString("source", label).apply()
        _state.update { it.copy(source = label, filesUpdate = null) }
    }

    private fun rawUrl(file: String): String {
        val repo = PluginRepositories.parse(_state.value.source)
        val ref = repo.ref.ifBlank { "main" }
        return "https://raw.githubusercontent.com/${repo.slug}/$ref/$SCRIPTS_PATH/$file"
    }

    fun downloadSetupFiles() = runTask("files") { fetchSetupFiles() }

    private suspend fun fetchSetupFiles() {
        _state.update { it.copy(progress = "Reading the file list…") }
        val listUrl = rawUrl("files.json")
        appendLog("Source: ${_state.value.source}")
        appendLog(listUrl)
        val index = JSONObject(httpGet(listUrl))
        val version = index.optString("version").ifBlank { throw IllegalStateException("files.json has no version") }
        val files = index.optJSONArray("files") ?: throw IllegalStateException("files.json lists no files")
        shareDir.mkdirs()
        for (i in 0 until files.length()) {
            val name = files.getString(i)
            require(Regex("[A-Za-z0-9._-]+").matches(name)) { "Bad file name in files.json: $name" }
            _state.update { it.copy(progress = "Downloading $name (${i + 1}/${files.length()})…") }
            val target = File(shareDir, name)
            val partial = File(shareDir, "$name.part")
            partial.writeText(httpGet(rawUrl(name)))
            if (!partial.renameTo(target)) { partial.copyTo(target, overwrite = true); partial.delete() }
            if (!name.endsWith(".json")) runCatching { Os.chmod(target.absolutePath, 493) }
            appendLog("✓ $name")
        }
        File(shareDir, "files.json").writeText(index.toString(1))
        appendLog("✓ Setup files $version in ${shareDir.absolutePath}")
        _state.update { it.copy(filesUpdate = null) }
        // New adev / adev-new versions reach the terminal through the launcher step
        if (Component.LAUNCHER in _state.value.installed) shellTask("Updating the adev commands…", "launcher", 600)
    }

    fun checkForUpdate() = scope.launch {
        runCatching { JSONObject(httpGet(rawUrl("files.json"))).optString("version") }
            .onSuccess { remote ->
                val local = _state.value.filesVersion
                _state.update { it.copy(filesUpdate = remote.takeIf { v -> v.isNotBlank() && v != local }) }
            }
            .onFailure { Log.w(TAG, "update check failed: ${it.message}") }
    }

    // ---------------- install ----------------

    /** [wanted] plus whatever they need that is missing, in install order. */
    fun plan(wanted: Collection<Component>, reinstall: Boolean = false): List<Component> {
        val installed = _state.value.installed
        val result = mutableSetOf<Component>()
        for (c in wanted) {
            c.needs.filter { it !in installed }.forEach { result.add(it) }
            if (reinstall || c !in installed) result.add(c)
        }
        return result.sortedBy { it.ordinal }
    }

    /** Installs one component (and what it needs); installs it again when it is already there (repair / update). */
    fun install(component: Component) = installAll(plan(listOf(component), reinstall = true), single = component)

    /** Installs [components] (already planned) one step after another, stopping at the first failure. */
    fun installAll(components: List<Component>, single: Component? = null) {
        if (components.isEmpty()) {
            report("Everything selected is already installed.")
            return
        }
        runTask(single?.step ?: "batch") {
            if (!_state.value.filesReady) fetchSetupFiles()
            _state.update { it.copy(batch = components, batchIndex = 0) }
            for ((i, c) in components.withIndex()) {
                _state.update { it.copy(installing = c, batchIndex = i) }
                val label = if (components.size > 1) "Step ${i + 1} of ${components.size} · ${c.label}" else c.label
                if (!shellTask("$label…", c.step, 3600)) return@runTask
                refreshNow()
            }
            report(if (components.size == 1) "${components[0].label} installed." else "Installed ${components.size} parts.")
        }
    }

    /** Creates (once) and builds a hello-world app of [framework] in ~/AndroidProjects, to check the setup works. */
    fun testBuild(framework: Framework) = runTask("test-${framework.key}") {
        if (shellTask("Building a ${framework.label} hello world (the first build downloads a lot and takes several minutes)…", "test ${framework.key}", 3600)) {
            report("${framework.label} works: the test APK is ${testApk(framework)}")
        }
    }

    /** Opens Android's package installer for a built APK; first asks for "install unknown apps" when not allowed yet. */
    fun installApk(path: String) {
        val ctx = appContext
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && !ctx.packageManager.canRequestPackageInstalls()) {
                ctx.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:${ctx.packageName}"))
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                report("Allow AntiGem to install apps, then tap Install again.")
                return
            }
            val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", File(path))
            ctx.startActivity(
                android.content.Intent(android.content.Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { report("Could not open the installer: ${it.message}", isError = true) }
    }

    fun stop() {
        val pid = runCatching { pidFile.readText().trim().toInt() }.getOrNull()
        if (pid != null) scope.launch { killTree(pid) }
        job?.cancel()
        report("Stopped. Run the step again to finish it: it picks up where it left off.", isError = true)
    }

    fun runDoctor() = runTask("doctor") { shellTask("Checking the tools…", "doctor", 300) }

    fun cleanCache() = runTask("clean-cache") {
        if (shellTask("Deleting Gradle's caches…", "clean-cache", 600)) report("Gradle's caches were deleted. The next build downloads what it needs again.")
    }

    fun uninstallFlutter() = runTask("uninstall-flutter") {
        if (shellTask("Removing Flutter…", "uninstall-flutter", 600)) report("Flutter removed.")
    }

    fun uninstall() = runTask("uninstall") {
        if (shellTask("Removing the Android tools…", "uninstall", 900)) report("Removed the Android SDK, Flutter, Gradle's files and adev. The container, Java, Node.js and your projects stay.")
    }

    // ---------------- the skill plugin ----------------

    /** Installs (or updates) the Android Development skill plugin from the source repository. */
    fun installSkillPlugin() = runTask("plugin") {
        PluginRepositories.init(appContext)
        val wanted = PluginRepositories.parse(_state.value.source)
        _state.update { it.copy(progress = "Adding ${wanted.label} to the plugin repositories…") }
        val repo = PluginRepositories.repos.firstOrNull { it.slug.equals(wanted.slug, ignoreCase = true) }
            ?: withContext(Dispatchers.Main) {
                val plain = if (wanted.ref == "main") wanted.copy(ref = "") else wanted
                PluginRepositories.add(plain)
                plain
            }
        appendLog("Repository: ${repo.label}")
        _state.update { it.copy(progress = "Reading ${repo.label}…") }
        PluginRepositories.refresh(repo)
        val listing = PluginRepositories.listings[repo.label]
            ?: throw IllegalStateException(PluginRepositories.errors[repo.label] ?: "Could not read ${repo.label}")
        val plugin = listing.plugins.firstOrNull { it.id == PLUGIN_ID || it.path.substringAfterLast('/') == PLUGIN_ID }
            ?: throw IllegalStateException("${repo.label} has no Android Development plugin")
        val existing = PluginRepositories.installedFor(repo, plugin)
        _state.update { it.copy(progress = "Installing the Android Development skill ${plugin.version}…") }
        val result = PluginRepositories.install(repo, plugin, existing?.folderName ?: PLUGIN_ID, existing?.id)
        appendLog("✓ ${result.name} ${result.version} in ${result.dirPath}")
        report("Android Development skill ${result.version} installed. Give it to an agent with /plu: in chat, or with the Custom Plugin MCP preset in the agent's MCP settings.")
    }

    // ---------------- helpers ----------------

    private fun runTask(task: String, block: suspend () -> Unit) {
        if (job?.isActive == true) {
            report("Something is already running. Wait for it, or tap Stop.", isError = true)
            return
        }
        // One apt at a time in this container: two installs at once would wait on each other's lock.
        if (_state.value.busy) {
            report("A setup is already running in the same container. Wait for it to finish.", isError = true)
            return
        }
        job = scope.launch {
            _state.update {
                it.copy(task = task, logTask = task, log = emptyList(), progress = null, message = null, isError = false,
                    installing = null, batch = emptyList(), batchIndex = 0)
            }
            acquireWakeLock()
            try {
                block()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "$task failed", e)
                appendLog("✗ ${e.message ?: e.javaClass.simpleName}")
                report(e.message ?: "Failed", isError = true)
            } finally {
                releaseWakeLock()
                pidFile.delete()
                refreshNow()
                _state.update { it.copy(task = null, progress = null, installing = null) }
            }
        }
    }

    /** Runs `android-setup.sh <step>`, streaming its output into the log; false (and an error message) on failure. */
    private suspend fun shellTask(progress: String, step: String, timeoutSeconds: Long): Boolean {
        // Self-heal: after a container install or a data reset the four small files can be gone. They are
        // fetched again instead of stopping the step with "the setup files are missing".
        if (!File(shareDir, "android-setup.sh").exists()) {
            appendLog("Setup files missing, downloading them again…")
            fetchSetupFiles()
        }
        val script = File(guestShare, "android-setup.sh")
        // The container install empties files/ubuntu, so the scripts are put back before every step.
        runCatching {
            guestShare.mkdirs()
            // nvm's installer refuses a $NVM_DIR that does not exist already (only ~/.nvm is created for it),
            // and the script points NVM_DIR at /opt/antigem/nvm: without this, Node.js fails on every phone.
            File(ubuntu, "opt/antigem/nvm").mkdirs()
            shareDir.listFiles()?.filter { it.isFile }?.forEach { f ->
                val target = File(guestShare, f.name)
                if (!target.exists() || target.length() != f.length()) f.copyTo(target, overwrite = true)
            }
            File(guestShare, "android-setup.sh").setExecutable(true)
        }
        if (!script.exists()) throw IllegalStateException(
            "The setup files could not be put into the container. Check the network, then press Download again."
        )
        _state.update { it.copy(progress = progress) }
        appendLog("$ bash android-setup.sh $step")
        // The command runs INSIDE the container, so it must name the guest paths: a host path like
        // /data/user/0/…/files/ubuntu/opt/… does not exist there and bash reported "No such file or directory".
        // $$ is this shell, and exec keeps its PID for the script: Stop kills that process tree
        val command = "echo \$\$ > '$GUEST_SHARE/.task.pid'; exec bash '$GUEST_SHARE/android-setup.sh' $step < /dev/null"
        val result = LocalEnvironmentManager.executeCommand(
            command, appContext, timeoutSeconds = timeoutSeconds,
            customEnv = mapOf(
                "DEBIAN_FRONTEND" to "noninteractive",
                // The script's chroot mode: tools under /opt/antigem, commands in /usr/local/bin, projects in
                // /root — the layout of the container this app already runs, not Termux's prefix.
                "ANTIGEM_RUNTIME" to "chroot",
                "ANTIGEM_USER" to "root"
            ),
            onOutputLine = { line -> if (line.isNotBlank()) appendLog(line.trimEnd()) }
        )
        if (result.exitCode != 0) {
            val last = _state.value.log.lastOrNull { it.startsWith("✗") }?.removePrefix("✗ ")
            report(last ?: "The $step step failed (exit ${result.exitCode}). Check the log, then run it again.", isError = true)
            return false
        }
        return true
    }

    private fun appendLog(line: String) = _state.update { it.copy(log = (it.log + line).takeLast(600)) }

    private fun acquireWakeLock() {
        runCatching {
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AntiGem:android-dev-setup").apply {
                setReferenceCounted(false)
                acquire(3 * 60 * 60 * 1000L)
            }
        }.onFailure { Log.w(TAG, "wake lock: ${it.message}") }
    }

    private fun releaseWakeLock() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
    }

    /** SIGTERM to [root] and every process under it (read from /proc; all run as this app's UID), SIGKILL to survivors. */
    private suspend fun killTree(root: Int) {
        fun children(): Map<Int, List<Int>> = File("/proc").listFiles().orEmpty().mapNotNull { dir ->
            val pid = dir.name.toIntOrNull() ?: return@mapNotNull null
            val stat = runCatching { File(dir, "stat").readText() }.getOrNull() ?: return@mapNotNull null
            val ppid = stat.substringAfterLast(')').trim().split(' ').getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
            ppid to pid
        }.groupBy({ it.first }, { it.second })

        fun tree(): List<Int> {
            val map = children()
            val out = mutableListOf(root)
            var i = 0
            while (i < out.size) { out.addAll(map[out[i]].orEmpty()); i++ }
            return out
        }
        tree().forEach { runCatching { Os.kill(it, OsConstants.SIGTERM) } }
        delay(1500)
        tree().forEach { pid -> if (File("/proc/$pid").exists()) runCatching { Os.kill(pid, OsConstants.SIGKILL) } }
    }

    private suspend fun httpGet(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("User-Agent", "AntiGem/${BuildConfig.VERSION_NAME}").build()
        http.newCall(request).execute().use { response ->
            if (response.code == 404) throw IllegalStateException("Not found: $url (is the repository pushed and the source right?)")
            if (!response.isSuccessful) throw IllegalStateException("Download failed (HTTP ${response.code}): $url")
            response.body?.string() ?: throw IllegalStateException("Empty response: $url")
        }
    }
}
