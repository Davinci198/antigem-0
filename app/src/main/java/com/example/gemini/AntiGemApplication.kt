package com.example.gemini

import android.app.Application
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import android.util.Log
import com.example.gemini.data.adb.AdbConnectManager
import com.example.gemini.data.preferences.AuthPreferences
import com.example.gemini.data.updater.PluginUpdateCheckWorker
import com.example.gemini.data.updater.UpdateCheckWorker
import com.example.gemini.ui.privatespace.L
import com.telemetrydeck.sdk.TelemetryDeck
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.security.MessageDigest
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

class AntiGemApplication : Application(), coil.ImageLoaderFactory {
    /**
     * Images that live on the bridge (a server's files, attachments) need the security header, which Coil's
     * default client does not send. Only requests to the bridge address get it.
     */
    override fun newImageLoader(): coil.ImageLoader {
        val client = okhttp3.OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val bridge = com.example.gemini.data.preferences.AuthPreferences.currentBridgeHttpUrl.toHttpUrlOrNull()
                val sameServer = bridge != null && req.url.host == bridge.host && req.url.port == bridge.port
                chain.proceed(
                    if (sameServer) req.newBuilder()
                        .header(com.example.gemini.data.preferences.AuthPreferences.currentFramedHeader, "true").build()
                    else req
                )
            }
            .build()
        return coil.ImageLoader.Builder(this).okHttpClient(client).build()
    }

    override fun onCreate() {
        super.onCreate()
        // init the Private Space string resources before any screen reads them
        L.init(this)
        // a crash opens the crash screen (with the report) instead of the app just vanishing
        com.example.gemini.crash.CrashHandler.install(this)
        // the crash screen's own process needs none of the startup below
        if (com.example.gemini.crash.CrashHandler.isCrashProcess(this)) return
        // loads the saved server addresses, Remote mode and the SSH key into memory before anything connects
        com.example.gemini.data.preferences.AuthPreferences(this)
        UpdateCheckWorker.schedule(this)
        PluginUpdateCheckWorker.schedule(this)
        // Google sign-in now belongs to the agy CLI; wipe the token older builds kept here.
        CoroutineScope(Dispatchers.IO).launch { AuthPreferences(this@AntiGemApplication).purgeLegacyOAuthState() }
        // Reconnects adb when Wireless debugging turns back on (it gets a new port every time)
        AdbConnectManager.init(this)
        com.example.gemini.data.ssh.SshSessionFactory.init(this)
        // Reply handlers exist before any screen: a shade reply can cold-start the process, and an
        // activity-scoped install would find no handler and drop the text.
        com.example.gemini.data.context.GlobalContext.init(this)
        com.example.gemini.data.attention.AttentionHub.replyHandler = { chatId, text ->
            com.example.gemini.ui.chat.ChatReplyRouter.route(
                com.example.gemini.ui.chat.ChatViewModelHolder.get(this), chatId, text
            )
        }
        com.example.gemini.data.attention.TeamReplyHook.handler = { chatId, text ->
            com.example.gemini.ui.chat.ChatReplyRouter.route(
                com.example.gemini.ui.chat.ChatViewModelHolder.get(this), chatId, text
            )
        }
        // picture pets (pet packs): the list loads in the background; power state for their still frames
        com.example.gemini.ui.components.pet.pack.PetPacks.init(this)
        com.example.gemini.ui.components.pet.pack.PetStore.init(this)
        com.example.gemini.ui.components.pet.pack.PackPower.start(this)

        // The palette the user picked, read by every screen.
        com.example.gemini.theme.ThemePrefs.init(this)
        com.example.gemini.theme.ChatWallpaper.init(this)

        // The DSH page runs its own harness (`dsh web`) and booting one costs about ten seconds on the
        // phone. The original app's page feels instant because its harness is already running when the page
        // is opened, so warm ours here for a user who uses the page: by the time they tap it, the server is
        // up. The idle stop still closes it (30 minutes by default), so a phone whose user never shows the
        // page pays nothing.
        run {
            val prefs = com.example.gemini.data.agent.dsh.DshPreferences(this)
            val home = java.io.File(
                com.example.gemini.data.local.LocalEnvironmentManager.getUbuntuRootDir(this),
                com.example.gemini.data.agent.dsh.DshGuestPaths.DSH_HOME.trimStart('/'),
            )
            // Either signal is enough: the preference (written when the page is opened) or the page's own
            // profile on disk, which exists only after `dsh web` ran once. The second one carries the case
            // where the flag never landed, and it is the same fact.
            val pageProfile = java.io.File(home, "profiles/web").isDirectory
            val used = prefs.webPageUsed() || pageProfile
            // Browser access is the only reason a web harness has to run without the page open: it is the
            // server the browser talks to. Without it, a page that was opened once used to keep a ~380 MB
            // Node process alive from every cold start, for a page nobody had opened.
            val browserAccess = prefs.web.value
            Log.i("DshPrewarm", "page used=$used browserAccess=$browserAccess (pref=${prefs.webPageUsed()}, profile=$pageProfile)")
            if (used && browserAccess) {
                CoroutineScope(Dispatchers.IO).launch {
                    // Let the first frame and the saved state load first: the boot is CPU-heavy and would
                    // otherwise compete with the screen the user actually opened.
                    delay(2_000)
                    if (com.example.gemini.data.agent.dsh.DshWebServer.isRunning()) {
                        Log.i("DshPrewarm", "already running, nothing to warm")
                        return@launch
                    }
                    // Only warm a payload that is already there: a missing one is a provisioning job (a
                    // download) that belongs to the page, never to an app start the user did not ask for.
                    // The payload's own bin entry, not `/usr/local/bin/dsh`: that one is a guest symlink the
                    // rootfs does not carry as a file, which is why the first check never found anything.
                    val dshBin = java.io.File(
                        com.example.gemini.data.local.LocalEnvironmentManager.getUbuntuRootDir(this@AntiGemApplication),
                        com.example.gemini.data.agent.dsh.DshGuestPaths.DSH_PAYLOAD,
                    )
                    if (!dshBin.isFile) {
                        Log.i("DshPrewarm", "no payload at ${dshBin.absolutePath}; leaving the boot to the page")
                        return@launch
                    }
                    // The web profile's MCP rows carry the bridge port and token, and the boot stamps them:
                    // warming before the in-app bridge listens would write rows that point nowhere. The
                    // activity starts the bridge, so give it a moment; with none, leave the boot to the page.
                    var bridgePort = com.example.gemini.data.agent.dsh.DshMaintenance.liveBridgePort()
                    var waited = 0
                    while (bridgePort == null && waited < 10_000) {
                        delay(500)
                        waited += 500
                        bridgePort = com.example.gemini.data.agent.dsh.DshMaintenance.liveBridgePort()
                    }
                    if (bridgePort == null) {
                        Log.i("DshPrewarm", "no bridge yet, leaving the boot to the page")
                        return@launch
                    }
                    Log.i("DshPrewarm", "warming the DSH web harness in the background (bridge port $bridgePort)")
                    runCatching {
                        com.example.gemini.data.agent.dsh.DshWebServer.start(this@AntiGemApplication) { line ->
                            Log.d("DshPrewarm", line)
                        }
                    }.onFailure { Log.w("DshPrewarm", "prewarm failed: ${it.message}") }
                }
            }
        }
        // Fork builds are signed with a different key, so analytics stays off for them.
        // Return silently: the old toast nagged on every cold start and looked like a
        // system notification.
        if (!BuildConfig.DEBUG && !isOfficialRelease()) return
        TelemetryDeck.start(
            this,
            TelemetryDeck.Builder()
                .appID("D98008E6-EEE4-4BBC-97A2-E3790251AECF")
                .namespace("com.santoshkurmi")
                .defaultUser(SimpleTelemetryId.getUniqueUserId(this))
                .testMode(BuildConfig.DEBUG)
                .showDebugLogs(BuildConfig.DEBUG)
                .sendNewSessionBeganSignal(true)
        )

    }

    private fun isOfficialRelease(): Boolean = runCatching {
        val signatures: Array<Signature>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo ?: return false
            if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES).signatures
        }
        signatures.orEmpty().any { sig ->
            MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
                .joinToString("") { "%02X".format(it) } == RELEASE_CERT_SHA256
        }
    }.getOrDefault(false)

    private companion object {
        // SHA-256 of the release.jks certificate (alias "antigem"). Public, safe to commit.
        const val RELEASE_CERT_SHA256 = "CCF2C681063BA941641519E4EAC7F024E92880CCD06EED5070DAA9717380F315"
    }
}
