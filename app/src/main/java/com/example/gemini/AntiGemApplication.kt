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

        // No `dsh web` prewarm. The harness page now lives in the browser, as upstream's does, and the
        // process boots when "Browser access" asks for its link. A cold start used to keep ~380 MB of Node
        // alive for a page nobody had opened.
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
