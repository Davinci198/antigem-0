package com.example.gemini.ui.settings

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.BuildConfig
import com.example.gemini.R
import com.example.gemini.data.local.LocalServerManager
import com.example.gemini.data.local.LocalServerStatus
import com.example.gemini.data.preferences.AuthPreferences
import com.example.gemini.data.remote.AdbTunnel
import com.example.gemini.data.remote.RemoteServerManager
import com.example.gemini.data.ssh.SshSessionFactory
import com.example.gemini.domain.model.ToolOutcome
import com.example.gemini.theme.ClaudeTerracotta
import com.example.gemini.theme.QuotaGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

// ==========================================
// SUB-SCREEN 2: SERVERS & CONNECTIVITY
// Local (the phone runs the bridge) or Remote (a VPS runs it and the app manages it over SSH)
// ==========================================

private fun describeNetworkError(context: Context, e: Throwable): String = when (e) {
    is java.net.UnknownHostException -> context.getString(R.string.servers_err_unknown_host)
    is java.net.SocketTimeoutException -> context.getString(R.string.servers_err_timeout)
    is java.net.ConnectException -> context.getString(R.string.servers_err_connection_refused)
    is javax.net.ssl.SSLException -> context.getString(R.string.servers_err_tls, e.message?.take(80).orEmpty())
    else -> e.message?.take(100) ?: e.javaClass.simpleName
}

/** HTTP reachability of the hub address (any answer below 500 means something answers; 502-504 is a proxy that cannot reach the hub). */
private suspend fun probeHub(context: Context, url: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
    try {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        val code = try { conn.responseCode } finally { conn.disconnect() }
        when {
            code in 502..504 -> false to context.getString(R.string.servers_probe_proxy_unreachable, code)
            code in 200..499 -> true to context.getString(R.string.servers_probe_answered_http, code)
            else -> false to context.getString(R.string.servers_probe_answered_http, code)
        }
    } catch (e: Exception) {
        false to describeNetworkError(context, e)
    }
}

/** Health + token check of the bridge, using the token typed in the field (even before it is saved). */
private suspend fun probeBridge(context: Context, base: String, token: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
    val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).callTimeout(15, TimeUnit.SECONDS)
        .build()
    try {
        val health = client.newCall(Request.Builder().url("${base.trimEnd('/')}/api/health").build()).execute()
        health.use {
            if (!it.isSuccessful) return@withContext false to context.getString(R.string.servers_probe_health_http, it.code)
        }
        val header = AuthPreferences.buildFramedHeader(token)
        val info = client.newCall(
            Request.Builder().url("${base.trimEnd('/')}/api/server/info").header(header, "true").build()
        ).execute()
        info.use {
            when (it.code) {
                200 -> {
                    val json = runCatching { JSONObject(it.body?.string().orEmpty()) }.getOrNull()
                    val os = json?.optString("os").orEmpty()
                    val arch = json?.optString("arch").orEmpty()
                    val home = json?.optString("home").orEmpty()
                    val detail = if (home.isNotBlank()) context.getString(R.string.servers_probe_home_suffix, home) else ""
                    true to "$os/$arch" + detail
                }
                401 -> false to context.getString(R.string.servers_probe_token_rejected)
                404 -> true to context.getString(R.string.servers_probe_old_bridge)
                429 -> false to context.getString(R.string.servers_probe_too_many_tokens)
                else -> false to context.getString(R.string.servers_probe_info_http, it.code)
            }
        }
    } catch (e: Exception) {
        false to describeNetworkError(context, e)
    }
}

/**
 * The two listeners cannot share a host:port, and the hub cannot take the port the app's own bridge (8777)
 * already binds. Returns the message to show, or null when the pair is fine.
 */
private fun addressClash(context: Context, hubText: String, bridgeText: String): String? {
    val hub = AuthPreferences.normalizeServerUrl(hubText, BuildConfig.HUB_PORT) ?: return null
    val bridge = AuthPreferences.normalizeServerUrl(bridgeText, BuildConfig.BRIDGE_PORT) ?: return null
    val hubHost = AuthPreferences.hostOf(hub)
    val bridgeHost = AuthPreferences.hostOf(bridge)
    fun portOf(url: String): Int = runCatching { java.net.URI(url).port }.getOrDefault(-1)
    val hubPort = portOf(hub)
    val bridgePort = portOf(bridge)
    // 127.0.0.1 and localhost are the same listener on the phone, so the port alone is the clash there.
    val bothLoopback = AuthPreferences.isLoopbackHost(hubHost) && AuthPreferences.isLoopbackHost(bridgeHost)
    if ((hubHost == bridgeHost || bothLoopback) && hubPort > 0 && hubPort == bridgePort) {
        return context.getString(R.string.servers_address_clash_same, hubPort)
    }
    if (bothLoopback) {
        // Ports the phone already binds for the app itself (browser/MCP) or for adb/CDP. The Go bridge
        // log.Fatalf-s on a failed bind, so a typo here used to kill the whole server.
        val taken = listOf(
            BuildConfig.BROWSER_MCP_PORT, // 8777, the app's own bridge
            5037,                          // adb server
            5040,                          // adb fork server used by this setup
            9222,                          // Chrome DevTools
        )
        val hit = listOf(hubPort, bridgePort).firstOrNull { it > 0 && it in taken }
        if (hit != null) return context.getString(R.string.servers_address_clash_reserved, hit)
    }
    return null
}

/** Green only for a real success, red only for a real failure: a probe in flight is neutral, not an error. */
private fun resultColor(outcome: ToolOutcome, subtle: Color): Color = when (outcome) {
    ToolOutcome.Success -> QuotaGreen
    ToolOutcome.Failure -> Color.Red
    else -> subtle
}

/** One server's on/off switch, with the state word beside it. */
@Composable
private fun ServerSwitchRow(label: String, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            stringResource(if (enabled) R.string.servers_server_on else R.string.servers_server_off),
            fontSize = 11.sp,
            color = if (enabled) QuotaGreen else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
        )
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = enabled,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = QuotaGreen),
        )
    }
}

@Composable
internal fun ServersSubScreen(
    currentHubUrl: String,
    currentBridgeUrl: String,
    isServerOnline: Boolean,
    isBridgeOnline: Boolean = false,
    cardBg: Color,
    cardBorder: BorderStroke,
    onSaveServerUrls: (String, String) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val authPrefs = remember(context) { AuthPreferences(context) }

    val initSecurityToken = remember { authPrefs.getSecurityTokenSync() }
    var securityToken by remember { mutableStateOf(initSecurityToken) }
    // One switch per server: each can be stopped and tested without touching the other.
    var bridgeEnabled by remember { mutableStateOf(authPrefs.getBridgeEnabledSync()) }
    // The hub is the AGY agent: when that agent is switched off the bridge passes --no-hub whatever the
    // preference says, so the switch must show the state that is real, not the stored one.
    var hubEnabled by remember {
        mutableStateOf(
            authPrefs.getHubEnabledSync() &&
                com.example.gemini.domain.model.AgentKind.AGY in
                com.example.gemini.data.agent.AgentPreferences.enabledSync(context),
        )
    }

    var remote by remember { mutableStateOf(AuthPreferences.currentRemoteMode) }
    var hubText by remember { mutableStateOf(currentHubUrl.ifBlank { AuthPreferences.DEFAULT_HUB_URL }) }
    var bridgeText by remember { mutableStateOf(currentBridgeUrl.ifBlank { AuthPreferences.DEFAULT_BRIDGE_HTTP_URL }) }

    // local binaries
    var bridgeBinPath by remember { mutableStateOf(authPrefs.getAgyBridgeBinaryPathSync()) }
    var agyBinPath by remember { mutableStateOf(authPrefs.getAgyBinaryPathSync()) }
    var claudeBinPath by remember { mutableStateOf(authPrefs.getClaudeBinaryPathSync()) }
    // The other two agents take their paths the same way; the screen used to list only the three the bridge launches.
    var openCodeBinPath by remember { mutableStateOf(authPrefs.getOpenCodeBinaryPathSync()) }
    var hermesBinPath by remember { mutableStateOf(authPrefs.getHermesBinaryPathSync()) }

    // SSH (loaded from the saved settings)
    var sshHost by remember { mutableStateOf("") }
    var sshPort by remember { mutableStateOf("22") }
    var sshUser by remember { mutableStateOf("") }
    var sshPass by remember { mutableStateOf("") }
    var sshKey by remember { mutableStateOf(AuthPreferences.currentSshPrivateKey) }
    var sshPassphrase by remember { mutableStateOf(AuthPreferences.currentSshKeyPassphrase) }

    // server side paths and ports (blank = automatic)
    var remoteBridgeBin by remember { mutableStateOf(authPrefs.getRemoteBridgeBinSync()) }
    var remoteAgyBin by remember { mutableStateOf(authPrefs.getRemoteAgyBinSync()) }
    var remoteClaudeBin by remember { mutableStateOf(authPrefs.getRemoteClaudeBinSync()) }
    var remoteInstallDir by remember { mutableStateOf(authPrefs.getRemoteInstallDirSync()) }
    val (initListenBridge, initListenHub, initListenBind) = remember { authPrefs.getRemoteListenSync() }
    var listenBridge by remember { mutableStateOf(initListenBridge) }
    var listenHub by remember { mutableStateOf(initListenHub) }
    var listenBind by remember { mutableStateOf(initListenBind) }
    var showAdvanced by remember { mutableStateOf(false) }

    var hubTestStatus by remember { mutableStateOf<String?>(null) }
    var hubTestOutcome by remember { mutableStateOf(ToolOutcome.Unknown) }
    var isTestingHub by remember { mutableStateOf(false) }
    var bridgeTestStatus by remember { mutableStateOf<String?>(null) }
    var bridgeTestOutcome by remember { mutableStateOf(ToolOutcome.Unknown) }
    var isTestingBridge by remember { mutableStateOf(false) }
    var sshTestStatus by remember { mutableStateOf<String?>(null) }
    var sshTestOutcome by remember { mutableStateOf(ToolOutcome.Unknown) }
    var isTestingSsh by remember { mutableStateOf(false) }
    var saveFeedback by remember { mutableStateOf<String?>(null) }
    var saveIsError by remember { mutableStateOf(false) }
    var showRestartDialog by remember { mutableStateOf(false) }
    var showUnsavedDialog by remember { mutableStateOf(false) }
    var showServerLog by remember { mutableStateOf(false) }

    fun snapshot() = listOf(
        remote, hubText.trim(), bridgeText.trim(), bridgeBinPath.trim(), agyBinPath.trim(), claudeBinPath.trim(),
        openCodeBinPath.trim(), hermesBinPath.trim(),
        securityToken.trim(), sshHost.trim(), sshPort.trim(), sshUser.trim(), sshPass, sshKey.trim(), sshPassphrase,
        remoteBridgeBin.trim(), remoteAgyBin.trim(), remoteClaudeBin.trim(), remoteInstallDir.trim(),
        listenBridge.trim(), listenHub.trim(), listenBind.trim()
    ).joinToString("\u0001")

    var savedSnapshot by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val bridgeHost = AuthPreferences.hostOf(currentBridgeUrl)
        val storedHost = authPrefs.termuxSshHost.first()
        sshHost = if (AuthPreferences.currentRemoteMode && AuthPreferences.isLoopbackHost(storedHost) && bridgeHost.isNotBlank() && !AuthPreferences.isLoopbackHost(bridgeHost)) bridgeHost
        else if (AuthPreferences.currentRemoteMode) storedHost else ""
        sshPort = (if (AuthPreferences.currentRemoteMode) authPrefs.termuxSshPort.first() else 22).toString()
        sshUser = if (AuthPreferences.currentRemoteMode) authPrefs.termuxSshUser.first() else ""
        sshPass = if (AuthPreferences.currentRemoteMode) authPrefs.termuxSshPass.first() else ""
        savedSnapshot = snapshot()
    }
    val hasUnsavedChanges = savedSnapshot != null && snapshot() != savedSnapshot

    androidx.activity.compose.BackHandler(enabled = hasUnsavedChanges) { showUnsavedDialog = true }

    val keyPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            }.getOrNull().orEmpty()
            if (SshSessionFactory.looksLikePrivateKey(text)) {
                sshKey = text.trim()
                saveFeedback = null
            } else {
                Toast.makeText(context, context.getString(R.string.servers_toast_not_private_key), Toast.LENGTH_LONG).show()
            }
        }
    }

    if (showUnsavedDialog) {
        AlertDialog(
            onDismissRequest = { showUnsavedDialog = false },
            icon = { Icon(Icons.Outlined.Info, null, tint = ClaudeTerracotta, modifier = Modifier.size(28.dp)) },
            title = { Text(stringResource(R.string.servers_unsaved_title), fontWeight = FontWeight.Bold, fontSize = 17.sp) },
            text = {
                Text(
                    stringResource(R.string.servers_unsaved_text),
                    fontSize = 13.5.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                )
            },
            confirmButton = {
                Button(
                    onClick = { showUnsavedDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta),
                    shape = RoundedCornerShape(8.dp)
                ) { Text(stringResource(R.string.servers_keep_editing), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showUnsavedDialog = false
                    remote = AuthPreferences.currentRemoteMode
                    hubText = currentHubUrl
                    bridgeText = currentBridgeUrl
                    securityToken = initSecurityToken
                    bridgeBinPath = authPrefs.getAgyBridgeBinaryPathSync()
                    agyBinPath = authPrefs.getAgyBinaryPathSync()
                    claudeBinPath = authPrefs.getClaudeBinaryPathSync()
                    openCodeBinPath = authPrefs.getOpenCodeBinaryPathSync()
                    hermesBinPath = authPrefs.getHermesBinaryPathSync()
                    sshKey = AuthPreferences.currentSshPrivateKey
                    sshPassphrase = AuthPreferences.currentSshKeyPassphrase
                    remoteBridgeBin = authPrefs.getRemoteBridgeBinSync()
                    remoteAgyBin = authPrefs.getRemoteAgyBinSync()
                    remoteClaudeBin = authPrefs.getRemoteClaudeBinSync()
                    remoteInstallDir = authPrefs.getRemoteInstallDirSync()
                    listenBridge = initListenBridge; listenHub = initListenHub; listenBind = initListenBind
                    coroutineScope.launch {
                        sshHost = authPrefs.termuxSshHost.first().takeIf { AuthPreferences.currentRemoteMode } ?: ""
                        sshPort = (authPrefs.termuxSshPort.first().takeIf { AuthPreferences.currentRemoteMode } ?: 22).toString()
                        sshUser = authPrefs.termuxSshUser.first().takeIf { AuthPreferences.currentRemoteMode } ?: ""
                        sshPass = authPrefs.termuxSshPass.first().takeIf { AuthPreferences.currentRemoteMode } ?: ""
                    }
                }) { Text(stringResource(R.string.servers_discard_changes), color = MaterialTheme.colorScheme.error) }
            },
            shape = RoundedCornerShape(16.dp),
            containerColor = MaterialTheme.colorScheme.surface
        )
    }

    if (showRestartDialog) {
        AlertDialog(
            onDismissRequest = { showRestartDialog = false },
            icon = { Icon(Icons.Outlined.RestartAlt, null, tint = ClaudeTerracotta, modifier = Modifier.size(28.dp)) },
            title = { Text(stringResource(R.string.servers_restart_title), fontWeight = FontWeight.Bold, fontSize = 17.sp) },
            text = {
                Text(
                    if (remote) stringResource(R.string.servers_restart_text_remote)
                    else stringResource(R.string.servers_restart_text_local),
                    fontSize = 13.5.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRestartDialog = false
                        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
                        if (intent != null) {
                            context.startActivity(Intent.makeRestartActivityTask(intent.component))
                            Runtime.getRuntime().exit(0)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta),
                    shape = RoundedCornerShape(8.dp)
                ) { Text(stringResource(R.string.servers_reopen_now), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showRestartDialog = false }, shape = RoundedCornerShape(8.dp)) {
                    Text(stringResource(R.string.servers_later), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            shape = RoundedCornerShape(16.dp),
            containerColor = MaterialTheme.colorScheme.surface
        )
    }

    if (showServerLog) ServerLogDialog(context) { showServerLog = false }

    val subtle = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
    val clash = addressClash(context, hubText, bridgeText)

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ----- Where does the server run? -----
        Card(Modifier.fillMaxWidth(), RoundedCornerShape(14.dp), CardDefaults.cardColors(containerColor = cardBg), border = cardBorder) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Dns, null, tint = QuotaGreen, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.servers_remote_title), fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            if (remote) stringResource(R.string.servers_remote_subtitle_remote)
                            else stringResource(R.string.servers_remote_subtitle_local),
                            fontSize = 11.5.sp, color = subtle
                        )
                    }
                    Switch(
                        checked = remote,
                        onCheckedChange = {
                            remote = it
                            saveFeedback = null
                            if (it && AuthPreferences.isLoopbackHost(AuthPreferences.hostOf(bridgeText))) {
                                // a phone address makes no sense for a server: start from empty https boxes
                                hubText = ""
                                bridgeText = ""
                            } else if (!it) {
                                hubText = AuthPreferences.DEFAULT_HUB_URL
                                bridgeText = AuthPreferences.DEFAULT_BRIDGE_HTTP_URL
                            }
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = QuotaGreen)
                    )
                }
            }
        }

        // ----- The two addresses -----
        Card(Modifier.fillMaxWidth(), RoundedCornerShape(14.dp), CardDefaults.cardColors(containerColor = cardBg), border = cardBorder) {
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(R.string.servers_addresses_title), fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    if (remote) stringResource(R.string.servers_addresses_subtitle_remote)
                    else stringResource(R.string.servers_addresses_subtitle_local),
                    fontSize = 11.5.sp, color = subtle
                )
                Spacer(Modifier.height(12.dp))

                ServerSwitchRow(
                    label = stringResource(R.string.setui_servers_bridge),
                    enabled = bridgeEnabled,
                    onChange = { on ->
                        bridgeEnabled = on
                        LocalServerManager.setBridgeEnabled(context, on)
                        saveFeedback = context.getString(
                            if (on) R.string.servers_bridge_toggled_on else R.string.servers_bridge_toggled_off,
                        )
                        saveIsError = false
                        if (!on) {
                            bridgeTestStatus = null
                            bridgeTestOutcome = ToolOutcome.Unknown
                        }
                    },
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = bridgeText,
                    onValueChange = { bridgeText = it; saveFeedback = null; bridgeTestStatus = null; bridgeTestOutcome = ToolOutcome.Unknown },
                    label = { Text(stringResource(R.string.servers_bridge_address_label)) },
                    placeholder = { Text(if (remote) "https://bridge.example.com" else AuthPreferences.DEFAULT_BRIDGE_HTTP_URL) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                )
                Spacer(Modifier.height(10.dp))
                ServerSwitchRow(
                    label = stringResource(R.string.setui_servers_hub),
                    enabled = hubEnabled,
                    onChange = { on ->
                        hubEnabled = on
                        val restarted = LocalServerManager.setHubEnabled(context, on)
                        saveFeedback = context.getString(
                            when {
                                !restarted -> R.string.servers_hub_toggled_next
                                on -> R.string.servers_hub_toggled_on
                                else -> R.string.servers_hub_toggled_off
                            },
                        )
                        saveIsError = false
                        if (!on) {
                            hubTestStatus = null
                            hubTestOutcome = ToolOutcome.Unknown
                        }
                    },
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = hubText,
                    onValueChange = { hubText = it; saveFeedback = null; hubTestStatus = null; hubTestOutcome = ToolOutcome.Unknown },
                    label = { Text(stringResource(R.string.servers_hub_address_label)) },
                    placeholder = { Text(if (remote) "https://hub.example.com" else AuthPreferences.DEFAULT_HUB_URL) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.servers_ports_hint, BuildConfig.BRIDGE_PORT, BuildConfig.HUB_PORT),
                    fontSize = 11.sp, color = subtle
                )
                if (clash != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(clash, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = Color.Red)
                }

                if (remote) {
                    Spacer(Modifier.height(14.dp))
                    Text(stringResource(R.string.servers_server_ports_title), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        stringResource(R.string.servers_server_ports_text, BuildConfig.BRIDGE_PORT, BuildConfig.HUB_PORT),
                        fontSize = 11.sp, color = subtle
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(listenBridge, { listenBridge = it.filter(Char::isDigit); saveFeedback = null }, label = { Text(stringResource(R.string.servers_listen_bridge_label)) },
                            placeholder = { Text(BuildConfig.BRIDGE_PORT.toString()) }, modifier = Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(10.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        OutlinedTextField(listenHub, { listenHub = it.filter(Char::isDigit); saveFeedback = null }, label = { Text(stringResource(R.string.servers_listen_hub_label)) },
                            placeholder = { Text(BuildConfig.HUB_PORT.toString()) }, modifier = Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(10.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(listenBind, { listenBind = it; saveFeedback = null }, label = { Text(stringResource(R.string.servers_bind_label)) },
                        placeholder = { Text(stringResource(R.string.servers_bind_placeholder)) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                }

                Spacer(Modifier.height(12.dp))
                StatusLine(
                    bridgeEnabled && hubEnabled && (isServerOnline || hubTestOutcome == ToolOutcome.Success),
                    stringResource(R.string.setui_servers_hub),
                    AuthPreferences.normalizeServerUrl(hubText, BuildConfig.HUB_PORT) ?: stringResource(R.string.servers_invalid_address),
                    enabled = bridgeEnabled && hubEnabled,
                )
                hubTestStatus?.let { Text(it, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = resultColor(hubTestOutcome, subtle), modifier = Modifier.padding(top = 4.dp)) }
                Spacer(Modifier.height(6.dp))
                StatusLine(
                    bridgeEnabled && (isBridgeOnline || bridgeTestOutcome == ToolOutcome.Success),
                    stringResource(R.string.setui_servers_bridge),
                    AuthPreferences.normalizeServerUrl(bridgeText, BuildConfig.BRIDGE_PORT) ?: stringResource(R.string.servers_invalid_address),
                    enabled = bridgeEnabled,
                )
                bridgeTestStatus?.let { Text(it, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = resultColor(bridgeTestOutcome, subtle), modifier = Modifier.padding(top = 4.dp)) }

                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (!bridgeEnabled || !hubEnabled) {
                                // The hub is a child of the bridge: with either switched off there is nothing to reach.
                                hubTestStatus = context.getString(R.string.servers_test_off)
                                hubTestOutcome = ToolOutcome.Unknown
                                return@OutlinedButton
                            }
                            val url = AuthPreferences.normalizeServerUrl(hubText, BuildConfig.HUB_PORT)
                            if (url == null) { hubTestStatus = context.getString(R.string.servers_not_valid_address); hubTestOutcome = ToolOutcome.Failure; return@OutlinedButton }
                            // Both fields pointing at the same listener made the hub probe answer "reachable" for the
                            // bridge: an HTTP 200 on / proves something listens, not that it is the hub.
                            if (url == AuthPreferences.normalizeServerUrl(bridgeText, BuildConfig.BRIDGE_PORT)) {
                                hubTestStatus = context.getString(R.string.servers_probe_same_as_bridge, BuildConfig.HUB_PORT)
                                hubTestOutcome = ToolOutcome.Failure
                                return@OutlinedButton
                            }
                            isTestingHub = true
                            hubTestStatus = context.getString(R.string.servers_contacting, url)
                            coroutineScope.launch {
                                val (ok, msg) = probeHub(context, url)
                                isTestingHub = false
                                hubTestStatus = if (ok) context.getString(R.string.servers_hub_reachable, msg) else context.getString(R.string.servers_hub_failed, msg)
                                hubTestOutcome = if (ok) ToolOutcome.Success else ToolOutcome.Failure
                            }
                        },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp), enabled = !isTestingHub
                    ) {
                        if (isTestingHub) { CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 2.dp); Spacer(Modifier.width(6.dp)) }
                        Text(stringResource(R.string.servers_test_hub), fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            if (!bridgeEnabled) {
                                bridgeTestStatus = context.getString(R.string.servers_test_off)
                                bridgeTestOutcome = ToolOutcome.Unknown
                                return@OutlinedButton
                            }
                            val url = AuthPreferences.normalizeServerUrl(bridgeText, BuildConfig.BRIDGE_PORT)
                            if (url == null) { bridgeTestStatus = context.getString(R.string.servers_not_valid_address); bridgeTestOutcome = ToolOutcome.Failure; return@OutlinedButton }
                            isTestingBridge = true
                            bridgeTestStatus = context.getString(R.string.servers_contacting, url)
                            coroutineScope.launch {
                                val (ok, msg) = probeBridge(context, url, securityToken)
                                isTestingBridge = false
                                bridgeTestStatus = if (ok) context.getString(R.string.servers_bridge_reachable, msg) else context.getString(R.string.servers_bridge_failed, msg)
                                bridgeTestOutcome = if (ok) ToolOutcome.Success else ToolOutcome.Failure
                            }
                        },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp), enabled = !isTestingBridge
                    ) {
                        if (isTestingBridge) { CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 2.dp); Spacer(Modifier.width(6.dp)) }
                        Text(stringResource(R.string.servers_test_bridge), fontSize = 12.sp)
                    }
                }
            }
        }

        if (remote) {
            // ----- SSH -----
            Card(Modifier.fillMaxWidth(), RoundedCornerShape(14.dp), CardDefaults.cardColors(containerColor = cardBg), border = cardBorder) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Terminal, null, tint = ClaudeTerracotta, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.servers_ssh_title), fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            Text(
                                stringResource(R.string.servers_ssh_subtitle),
                                fontSize = 11.5.sp, color = subtle
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = sshHost, onValueChange = { sshHost = it; sshTestStatus = null; sshTestOutcome = ToolOutcome.Unknown; saveFeedback = null },
                            label = { Text(stringResource(R.string.servers_ssh_host_label)) }, placeholder = { Text(stringResource(R.string.servers_ssh_host_placeholder)) },
                            modifier = Modifier.weight(2f), singleLine = true, shape = RoundedCornerShape(10.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                        )
                        OutlinedTextField(
                            value = sshPort, onValueChange = { sshPort = it.filter(Char::isDigit); sshTestStatus = null; sshTestOutcome = ToolOutcome.Unknown; saveFeedback = null },
                            label = { Text(stringResource(R.string.servers_port_label)) }, modifier = Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(10.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = sshUser, onValueChange = { sshUser = it; sshTestStatus = null; sshTestOutcome = ToolOutcome.Unknown; saveFeedback = null },
                        label = { Text(stringResource(R.string.servers_user_label)) }, placeholder = { Text(stringResource(R.string.servers_user_placeholder)) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = sshPass, onValueChange = { sshPass = it; sshTestStatus = null; sshTestOutcome = ToolOutcome.Unknown; saveFeedback = null },
                        label = { Text(stringResource(R.string.servers_password_label)) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp),
                        visualTransformation = PasswordVisualTransformation()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = sshKey, onValueChange = { sshKey = it; sshTestStatus = null; sshTestOutcome = ToolOutcome.Unknown; saveFeedback = null },
                        label = { Text(stringResource(R.string.servers_private_key_label)) },
                        placeholder = { Text("-----BEGIN OPENSSH PRIVATE KEY-----") },
                        modifier = Modifier.fillMaxWidth().height(110.dp), minLines = 3, maxLines = 4, shape = RoundedCornerShape(10.dp),
                        textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                    )
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { keyPicker.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp)) {
                            Text(stringResource(R.string.servers_choose_key_file), fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                val text = cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                                if (SshSessionFactory.looksLikePrivateKey(text)) { sshKey = text.trim(); saveFeedback = null }
                                else Toast.makeText(context, context.getString(R.string.servers_toast_clipboard_no_key), Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp)
                        ) { Text(stringResource(R.string.servers_paste_key), fontSize = 12.sp) }
                    }
                    if (sshKey.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = sshPassphrase, onValueChange = { sshPassphrase = it; saveFeedback = null },
                            label = { Text(stringResource(R.string.servers_passphrase_label)) },
                            modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp),
                            visualTransformation = PasswordVisualTransformation()
                        )
                    }
                    sshTestStatus?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = if (sshTestOutcome == ToolOutcome.Success) QuotaGreen else Color.Red)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val host = sshHost.trim()
                                if (host.isBlank() || sshUser.isBlank()) { sshTestStatus = context.getString(R.string.servers_ssh_enter_host_user); sshTestOutcome = ToolOutcome.Failure; return@OutlinedButton }
                                isTestingSsh = true
                                sshTestStatus = context.getString(R.string.servers_ssh_connecting, host)
                                sshTestOutcome = ToolOutcome.Unknown
                                val prevKey = AuthPreferences.currentSshPrivateKey
                                val prevPass = AuthPreferences.currentSshKeyPassphrase
                                AuthPreferences.currentSshPrivateKey = sshKey.trim()
                                AuthPreferences.currentSshKeyPassphrase = sshPassphrase
                                coroutineScope.launch {
                                    val res = RemoteServerManager.testSsh(host, sshPort.toIntOrNull() ?: 22, sshUser.trim(), sshPass)
                                    AuthPreferences.currentSshPrivateKey = prevKey
                                    AuthPreferences.currentSshKeyPassphrase = prevPass
                                    isTestingSsh = false
                                    sshTestStatus = res.fold(
                                        { context.getString(R.string.servers_ssh_ok, it.replace('\n', ' ')) },
                                        { context.getString(R.string.servers_ssh_failed, it.message.orEmpty()) }
                                    )
                                    sshTestOutcome = if (res.isSuccess) ToolOutcome.Success else ToolOutcome.Failure
                                }
                            },
                            modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp), enabled = !isTestingSsh
                        ) {
                            if (isTestingSsh) { CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 2.dp); Spacer(Modifier.width(6.dp)) }
                            Text(stringResource(R.string.servers_test_ssh), fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                SshSessionFactory.forgetHostKey(sshHost.trim(), sshPort.toIntOrNull() ?: 22)
                                Toast.makeText(context, context.getString(R.string.servers_toast_host_key_forgotten), Toast.LENGTH_LONG).show()
                            },
                            modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp)
                        ) { Text(stringResource(R.string.servers_forget_host_key), fontSize = 12.sp) }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.servers_host_key_note),
                        fontSize = 11.sp, color = subtle
                    )

                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(thickness = 0.6.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).let { it },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.servers_advanced_title), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { showAdvanced = !showAdvanced }) { Text(stringResource(if (showAdvanced) R.string.servers_hide else R.string.servers_show), fontSize = 12.sp) }
                    }
                    if (showAdvanced) {
                        Text(stringResource(R.string.servers_leave_blank), fontSize = 11.sp, color = subtle)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(remoteBridgeBin, { remoteBridgeBin = it; saveFeedback = null }, label = { Text(stringResource(R.string.servers_remote_bridge_bin_label)) },
                            placeholder = { Text(stringResource(R.string.servers_placeholder_remote_bridge)) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(remoteAgyBin, { remoteAgyBin = it; saveFeedback = null }, label = { Text(stringResource(R.string.servers_remote_agy_bin_label)) },
                            placeholder = { Text(stringResource(R.string.servers_placeholder_remote_agy)) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(remoteClaudeBin, { remoteClaudeBin = it; saveFeedback = null }, label = { Text(stringResource(R.string.servers_remote_claude_bin_label)) },
                            placeholder = { Text(stringResource(R.string.servers_placeholder_claude_path)) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(remoteInstallDir, { remoteInstallDir = it; saveFeedback = null }, label = { Text(stringResource(R.string.servers_install_dir_label)) },
                            modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                    }
                }
            }

            // ----- live server control (only once Remote mode is active) -----
            if (AuthPreferences.currentRemoteMode) RemoteServerCard(cardBg, cardBorder, subtle, onShowLog = {
                RemoteServerManager.refreshLog(context)
                showServerLog = true
            })
        } else {
            // ----- local binaries -----
            Card(Modifier.fillMaxWidth(), RoundedCornerShape(14.dp), CardDefaults.cardColors(containerColor = cardBg), border = cardBorder) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Terminal, null, tint = ClaudeTerracotta, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.servers_binaries_title), fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            Text(stringResource(R.string.servers_binaries_subtitle), fontSize = 11.5.sp, color = subtle)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(bridgeBinPath, { bridgeBinPath = it; saveFeedback = null }, label = { Text(stringResource(R.string.servers_bridge_bin_label)) },
                        placeholder = { Text(authPrefs.getDefaultBridgeBinaryPath()) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(agyBinPath, { agyBinPath = it; saveFeedback = null }, label = { Text(stringResource(R.string.servers_agy_bin_label)) },
                        placeholder = { Text(authPrefs.getDefaultAgyBinaryPath()) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(claudeBinPath, { claudeBinPath = it; saveFeedback = null }, label = { Text(stringResource(R.string.servers_claude_bin_label)) },
                        placeholder = { Text(authPrefs.getDefaultClaudeBinaryPath()) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(openCodeBinPath, { openCodeBinPath = it; saveFeedback = null }, label = { Text(stringResource(R.string.servers_opencode_bin_label)) },
                        placeholder = { Text(authPrefs.getDefaultOpenCodeBinaryPath()) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(hermesBinPath, { hermesBinPath = it; saveFeedback = null }, label = { Text(stringResource(R.string.servers_hermes_bin_label)) },
                        placeholder = { Text(authPrefs.getDefaultHermesBinaryPath()) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.servers_binaries_note),
                        fontSize = 11.sp, color = subtle
                    )
                    if (com.example.gemini.data.local.LocalEnvironmentManager.isTermuxPackage(context)) {
                        Text(
                            stringResource(R.string.servers_binaries_termux_note),
                            fontSize = 11.sp, color = subtle
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            hubText = AuthPreferences.DEFAULT_HUB_URL
                            bridgeText = AuthPreferences.DEFAULT_BRIDGE_HTTP_URL
                            bridgeBinPath = authPrefs.getDefaultBridgeBinaryPath()
                            agyBinPath = authPrefs.getDefaultAgyBinaryPath()
                            claudeBinPath = authPrefs.getDefaultClaudeBinaryPath()
                            openCodeBinPath = authPrefs.getDefaultOpenCodeBinaryPath()
                            hermesBinPath = authPrefs.getDefaultHermesBinaryPath()
                            saveFeedback = context.getString(R.string.servers_reset_feedback)
                            saveIsError = false
                        },
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Outlined.RestartAlt, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.servers_reset_defaults), fontSize = 12.sp)
                    }
                }
            }
        }

        // ----- Security token -----
        Card(Modifier.fillMaxWidth(), RoundedCornerShape(14.dp), CardDefaults.cardColors(containerColor = cardBg), border = cardBorder) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Security, null, tint = ClaudeTerracotta, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.servers_token_title), fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            if (remote) stringResource(R.string.servers_token_subtitle_remote)
                            else stringResource(R.string.servers_token_subtitle_local),
                            fontSize = 11.5.sp, color = subtle
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = securityToken,
                    onValueChange = {
                        securityToken = it.take(AuthPreferences.TOKEN_LENGTH).filter { c -> c.isLetterOrDigit() }
                        saveFeedback = null
                    },
                    label = { Text(stringResource(R.string.servers_token_label)) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp),
                    trailingIcon = {
                        Text(
                            stringResource(R.string.servers_token_counter, securityToken.length), fontSize = 11.sp,
                            color = if (securityToken.length == AuthPreferences.TOKEN_LENGTH) QuotaGreen else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                            modifier = Modifier.padding(end = 12.dp)
                        )
                    }
                )
                Spacer(Modifier.height(8.dp))
                val framedHeader = AuthPreferences.buildFramedHeader(securityToken)
                Text(stringResource(R.string.servers_framed_header, framedHeader), fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { securityToken = AuthPreferences.generateRandomToken(); saveFeedback = null },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Outlined.Shuffle, null, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.servers_randomize), fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                            clipboard?.setPrimaryClip(android.content.ClipData.newPlainText(context.getString(R.string.servers_clip_label), framedHeader))
                            Toast.makeText(context, context.getString(R.string.servers_toast_copied_header, framedHeader), Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.servers_copy_header), fontSize = 12.sp)
                    }
                }
            }
        }

        saveFeedback?.let {
            Surface(Modifier.fillMaxWidth(), RoundedCornerShape(8.dp), color = (if (saveIsError) Color.Red else QuotaGreen).copy(alpha = 0.12f)) {
                Text(it, fontSize = 12.sp, color = if (saveIsError) Color.Red else QuotaGreen, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(10.dp))
            }
        }

        Button(
            onClick = {
                val hub = AuthPreferences.normalizeServerUrl(hubText, BuildConfig.HUB_PORT)
                val bridge = AuthPreferences.normalizeServerUrl(bridgeText, BuildConfig.BRIDGE_PORT)
                val problem = when {
                    bridge == null -> context.getString(R.string.servers_err_bridge_invalid)
                    hub == null -> context.getString(R.string.servers_err_hub_invalid)
                    remote && AuthPreferences.isLoopbackHost(AuthPreferences.hostOf(bridge)) && sshHost.isBlank() ->
                        context.getString(R.string.servers_err_remote_needs_address)
                    remote && sshHost.isBlank() -> context.getString(R.string.servers_err_enter_ssh_host)
                    remote && sshUser.isBlank() -> context.getString(R.string.servers_err_enter_ssh_user)
                    remote && sshPass.isBlank() && !SshSessionFactory.looksLikePrivateKey(sshKey) -> context.getString(R.string.servers_err_need_password_or_key)
                    remote && sshKey.isNotBlank() && !SshSessionFactory.looksLikePrivateKey(sshKey) -> context.getString(R.string.servers_err_key_invalid)
                    clash != null -> clash
                    else -> null
                }
                if (problem != null || hub == null || bridge == null) {
                    saveFeedback = problem ?: context.getString(R.string.servers_err_check_addresses)
                    saveIsError = true
                    return@Button
                }
                hubText = hub
                bridgeText = bridge
                onSaveServerUrls(hub, bridge)
                val tokenToSave = if (securityToken.length == AuthPreferences.TOKEN_LENGTH) securityToken else AuthPreferences.generateRandomToken()
                securityToken = tokenToSave
                coroutineScope.launch {
                    authPrefs.saveSecurityToken(tokenToSave)
                    authPrefs.saveRemoteModeSync(remote)
                    if (remote) {
                        authPrefs.saveSshSettings(sshHost.trim(), sshPort.toIntOrNull() ?: 22, sshUser.trim(), sshPass)
                        authPrefs.setUseSshTerminal(true)
                        authPrefs.saveSshKeySync(sshKey, sshPassphrase)
                        authPrefs.saveRemoteBinariesSync(remoteBridgeBin, remoteAgyBin, remoteClaudeBin)
                        authPrefs.saveRemoteInstallDirSync(remoteInstallDir)
                        authPrefs.saveRemoteListenSync(listenBridge, listenHub, listenBind)
                    } else {
                        authPrefs.saveAgyBridgeBinaryPath(bridgeBinPath.trim().ifBlank { authPrefs.getDefaultBridgeBinaryPath() })
                        authPrefs.saveAgyBinaryPath(agyBinPath.trim().ifBlank { authPrefs.getDefaultAgyBinaryPath() })
                        authPrefs.saveClaudeBinaryPath(claudeBinPath.trim().ifBlank { authPrefs.getDefaultClaudeBinaryPath() })
                        authPrefs.saveOpenCodeBinaryPath(openCodeBinPath.trim().ifBlank { authPrefs.getDefaultOpenCodeBinaryPath() })
                        authPrefs.saveHermesBinaryPath(hermesBinPath.trim().ifBlank { authPrefs.getDefaultHermesBinaryPath() })
                    }
                }
                savedSnapshot = snapshot()
                saveFeedback = context.getString(R.string.servers_saved_feedback)
                saveIsError = false
                showRestartDialog = true
            },
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
        ) {
            Icon(Icons.Default.Save, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.servers_save_button), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun StatusLine(online: Boolean, label: String, address: String, enabled: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            Modifier.size(8.dp),
            shape = CircleShape,
            color = when {
                !enabled -> Color(0xFF9CA3AF)
                online -> QuotaGreen
                else -> Color.Red
            },
        ) {}
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.servers_status_line, label, address), fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
    }
}

/** Live controls of the SSH-managed server: connection, progress, start/stop and the MCP tunnels. */
@Composable
private fun RemoteServerCard(cardBg: Color, cardBorder: BorderStroke, subtle: Color, onShowLog: () -> Unit) {
    val context = LocalContext.current
    val status by LocalServerManager.status.collectAsState()
    val ssh by RemoteServerManager.sshState.collectAsState()
    val detail by RemoteServerManager.detail.collectAsState()
    val tunnels by RemoteServerManager.tunnels.collectAsState()

    val (label, color) = when (val s = status) {
        is LocalServerStatus.Running -> stringResource(R.string.servers_bridge_running_on_server) to QuotaGreen
        is LocalServerStatus.Starting -> stringResource(R.string.servers_starting) to Color(0xFFF59E0B)
        is LocalServerStatus.Stopping -> stringResource(R.string.servers_stopping) to Color(0xFFF59E0B)
        is LocalServerStatus.Stopped -> stringResource(R.string.servers_bridge_stopped) to Color(0xFF9CA3AF)
        is LocalServerStatus.Error -> s.message to Color.Red
        is LocalServerStatus.Idle -> stringResource(R.string.servers_not_started) to Color(0xFF9CA3AF)
    }

    Card(Modifier.fillMaxWidth(), RoundedCornerShape(14.dp), CardDefaults.cardColors(containerColor = cardBg), border = cardBorder) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.servers_control_title), fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Top) {
                Surface(Modifier.padding(top = 4.dp).size(8.dp), shape = CircleShape, color = color) {}
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = color)
                    if (detail.isNotBlank()) Text(detail, fontSize = 11.5.sp, color = subtle)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.servers_ssh_line, ssh.message),
                fontSize = 11.5.sp, color = if (ssh.connected) QuotaGreen else subtle
            )
            if (tunnels.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.servers_tunnels_title), fontSize = 11.sp, color = subtle)
                tunnels.forEach { Text(stringResource(R.string.servers_tunnel_item, it), fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = subtle) }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { LocalServerManager.startServer(context, forceRestart = false) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp)) { Text(stringResource(R.string.servers_start), fontSize = 12.sp) }
                OutlinedButton(onClick = { LocalServerManager.restartServer(context) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp)) { Text(stringResource(R.string.servers_restart), fontSize = 12.sp) }
                OutlinedButton(onClick = { LocalServerManager.stopServer() }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp)) { Text(stringResource(R.string.servers_stop), fontSize = 12.sp) }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onShowLog, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) { Text(stringResource(R.string.servers_server_log), fontSize = 12.sp) }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(thickness = 0.6.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
            Spacer(Modifier.height(12.dp))
            AdbTunnelSection(subtle)
        }
    }
}

/** "Let the server use this phone's adb": a reverse tunnel for the server's own `adb`. */
@Composable
private fun AdbTunnelSection(subtle: Color) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val adb by AdbTunnel.state.collectAsState()
    LaunchedEffect(Unit) { AdbTunnel.load(context) }
    var showPair by remember { mutableStateOf(false) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.servers_adb_title), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text(
                stringResource(R.string.servers_adb_text, adb.serverPort),
                fontSize = 11.sp, color = subtle
            )
        }
        Switch(
            checked = adb.enabled,
            onCheckedChange = { AdbTunnel.setEnabled(context, it) },
            colors = SwitchDefaults.colors(checkedTrackColor = QuotaGreen)
        )
    }
    if (adb.enabled) {
        Spacer(Modifier.height(6.dp))
        val status = when {
            adb.phonePort == null -> stringResource(R.string.servers_adb_not_found)
            adb.phoneMode == "tcpip" -> stringResource(R.string.servers_adb_fixed_port, adb.phonePort ?: 0)
            else -> stringResource(R.string.servers_adb_wireless_port, adb.phonePort ?: 0)
        }
        Text(status, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = if (adb.phonePort != null) QuotaGreen else Color(0xFFF59E0B))
        if (adb.message.isNotBlank()) Text(adb.message, fontSize = 11.sp, color = subtle)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.servers_on_the_server), fontSize = 11.sp, color = subtle)
        Text("adb connect 127.0.0.1:${adb.serverPort}", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
        Spacer(Modifier.height(8.dp))
        var installMsg by remember { mutableStateOf<String?>(null) }
        var installing by remember { mutableStateOf(false) }
        if (adb.message.contains("not installed on the server")) {
            OutlinedButton(
                enabled = !installing,
                onClick = {
                    installing = true; installMsg = context.getString(R.string.servers_adb_installing)
                    scope.launch {
                        val r = AdbTunnel.installServerAdb()
                        installing = false
                        installMsg = r.fold({ it }, { it.message ?: context.getString(R.string.servers_adb_install_failed) })
                    }
                },
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)
            ) { Text(stringResource(R.string.servers_adb_install_button), fontSize = 12.sp) }
            installMsg?.let { Text(it, fontSize = 11.sp, color = subtle, modifier = Modifier.padding(top = 4.dp)) }
            Spacer(Modifier.height(6.dp))
        }
        if (adb.phoneMode != "tcpip") {
            OutlinedButton(onClick = { showPair = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) {
                Text(stringResource(R.string.servers_adb_pair_button), fontSize = 12.sp)
            }
        }
    }
    if (showPair) AdbPairDialog(adb, onDismiss = {
        showPair = false
        scope.launch { AdbTunnel.stopPairingForward(context) }
    })
}

@Composable
private fun AdbPairDialog(adb: AdbTunnel.State, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var manualPort by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.servers_pair_title), fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column {
                Text(
                    stringResource(R.string.servers_pair_text),
                    fontSize = 12.5.sp, lineHeight = 17.sp
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = code, onValueChange = { code = it.filter(Char::isDigit).take(6) },
                    label = { Text(stringResource(R.string.servers_pair_code_label)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = manualPort, onValueChange = { manualPort = it.filter(Char::isDigit) },
                    label = { Text(stringResource(R.string.servers_pair_port_label)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                result?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it.second, fontSize = 12.sp, color = if (it.first) QuotaGreen else Color.Red)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && code.length == 6,
                onClick = {
                    busy = true; result = null
                    scope.launch {
                        val r = AdbTunnel.pairServer(context, code, manualPort.toIntOrNull())
                        busy = false
                        result = r.fold({ true to it }, { false to (it.message ?: context.getString(R.string.servers_pair_failed)) })
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta)
            ) { Text(if (busy) stringResource(R.string.servers_pairing) else stringResource(R.string.servers_pair)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.servers_close)) } },
        shape = RoundedCornerShape(16.dp),
        containerColor = MaterialTheme.colorScheme.surface
    )
}

@Composable
private fun ServerLogDialog(context: Context, onDismiss: () -> Unit) {
    val log by RemoteServerManager.log.collectAsState()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.servers_server_log), fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(Modifier.height(380.dp).verticalScroll(rememberScrollState(), reverseScrolling = true)) {
                Text(
                    log.ifBlank { context.getString(R.string.servers_log_empty) },
                    fontSize = 10.sp, fontFamily = FontFamily.Monospace, lineHeight = 13.sp
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.servers_close)) } },
        dismissButton = { TextButton(onClick = { RemoteServerManager.refreshLog(context) }) { Text(stringResource(R.string.servers_refresh)) } },
        shape = RoundedCornerShape(16.dp),
        containerColor = MaterialTheme.colorScheme.surface
    )
}
