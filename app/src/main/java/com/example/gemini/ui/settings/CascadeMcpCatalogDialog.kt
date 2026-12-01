package com.example.gemini.ui.settings

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.gemini.data.remote.dto.AvailableCascadePluginDto
import com.example.gemini.domain.model.McpServerState
import com.example.gemini.R
import com.example.gemini.theme.*
import com.example.gemini.ui.components.MarkdownContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CascadeMcpCatalogDialog(
    availablePlugins: List<AvailableCascadePluginDto>,
    isLoading: Boolean,
    installingPluginId: String?,
    existingServers: List<McpServerState>,
    onSearch: (String) -> Unit,
    onInstallPlugin: (AvailableCascadePluginDto) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedReadmeUrl by remember { mutableStateOf<Pair<String, String>?>(null) } // Pair(Title, URL)

    LaunchedEffect(Unit) {
        onSearch("")
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(ClaudeTerracotta.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Storefront,
                                contentDescription = null,
                                tint = ClaudeTerracotta,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.cascade_title),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.cascade_subtitle),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cascade_close))
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Search Bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = {
                        searchQuery = it
                        onSearch(it)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.cascade_search_placeholder), fontSize = 13.sp) },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = {
                                searchQuery = ""
                                onSearch("")
                            }) {
                                Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.cascade_clear), modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Plugins List
                if (isLoading && availablePlugins.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(color = ClaudeTerracotta, modifier = Modifier.size(32.dp))
                            Text(stringResource(R.string.cascade_loading), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                        }
                    }
                } else if (availablePlugins.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.cascade_no_results, searchQuery), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(availablePlugins, key = { it.id.ifBlank { it.title } }) { plugin ->
                            val isAlreadyInstalled = existingServers.any {
                                it.name.equals(plugin.id, ignoreCase = true) ||
                                it.name.equals(plugin.title, ignoreCase = true)
                            }
                            val isInstalling = installingPluginId == plugin.id

                            CascadePluginCard(
                                plugin = plugin,
                                isInstalled = isAlreadyInstalled,
                                isInstalling = isInstalling,
                                onInstall = { onInstallPlugin(plugin) },
                                onViewReadme = {
                                    if (plugin.readme.isNotBlank()) {
                                        selectedReadmeUrl = plugin.title to plugin.readme
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    // Readme viewer dialog
    selectedReadmeUrl?.let { (title, url) ->
        ReadmePreviewDialog(
            title = stringResource(R.string.cascade_doc_title, title),
            readmeUrl = url,
            onDismiss = { selectedReadmeUrl = null }
        )
    }
}

@Composable
private fun CascadePluginCard(
    plugin: AvailableCascadePluginDto,
    isInstalled: Boolean,
    isInstalling: Boolean,
    onInstall: () -> Unit,
    onViewReadme: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = plugin.title,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (plugin.trustLevel.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = GeminiBlue.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = plugin.trustLevel,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = GeminiBlue,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.cascade_id, plugin.id),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Install or Installed badge
                if (isInstalled) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = QuotaGreen.copy(alpha = 0.15f),
                        border = BorderStroke(1.dp, QuotaGreen.copy(alpha = 0.4f))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = QuotaGreen, modifier = Modifier.size(14.dp))
                            Text(stringResource(R.string.cascade_installed), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = QuotaGreen)
                        }
                    }
                } else {
                    Button(
                        onClick = onInstall,
                        enabled = !isInstalling,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        if (isInstalling) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = Color.White)
                        } else {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.cascade_install), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Text(
                text = plugin.description,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
            )

            // Transport type info & Readme button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (plugin.local != null && plugin.local.commands.isNotEmpty()) {
                    val cmd = plugin.local.commands.values.firstOrNull()?.template
                    Text(
                        text = stringResource(R.string.cascade_stdio_prefix) + "${cmd?.command ?: "CLI"} ${(cmd?.args ?: emptyList()).take(2).joinToString(" ")}...",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                } else if (plugin.remote != null && plugin.remote.template != null) {
                    Text(
                        text = stringResource(R.string.cascade_remote_prefix) + plugin.remote.template.serverUrl,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = GeminiBlue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (plugin.readme.isNotBlank()) {
                    TextButton(
                        onClick = onViewReadme,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.cascade_readme), fontSize = 11.5.sp)
                    }
                }
            }
        }
    }
}

private const val MAX_README_BYTES = 2 * 1024 * 1024
private const val MAX_README_REDIRECTS = 3

/**
 * README links come from remote catalog data, so only plain https targets on
 * public hosts are accepted before the app opens a connection.
 */
private fun isSafeReadmeUrl(raw: String): Boolean {
    return try {
        val url = URL(raw)
        if (url.protocol != "https") return false
        val host = url.host.lowercase()
        if (host.isBlank() || host == "localhost" || host.endsWith(".localhost")) return false
        InetAddress.getAllByName(host).none { it.isBlockedHostAddress() }
    } catch (_: Exception) {
        false
    }
}

private fun InetAddress.isBlockedHostAddress(): Boolean {
    if (isAnyLocalAddress || isLoopbackAddress || isLinkLocalAddress ||
        isSiteLocalAddress || isMulticastAddress
    ) {
        return true
    }
    return when (address.size) {
        4 -> {
            val first = address[0].toInt() and 0xff
            val second = address[1].toInt() and 0xff
            first == 0 || (first == 100 && second in 64..127) // this-network and CGNAT ranges
        }
        16 -> (address[0].toInt() and 0xfe) == 0xfc // IPv6 unique-local fc00::/7
        else -> false
    }
}

/**
 * Fetches the README over https only, validating every redirect hop so a
 * catalog entry cannot bounce the request at internal or local resources.
 */
private fun fetchReadmeText(rawUrl: String): String {
    var current = URL(rawUrl)
    var redirects = 0
    while (true) {
        if (!isSafeReadmeUrl(current.toString())) {
            error("Blocked README URL")
        }
        val conn = current.openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        try {
            val code = conn.responseCode
            if (code in 300..399) {
                if (++redirects > MAX_README_REDIRECTS) error("Too many redirects")
                val location = conn.getHeaderField("Location") ?: error("Redirect without Location")
                current = URL(current, location)
                continue
            }
            if (code !in 200..299) error("HTTP $code")
            return conn.inputStream.bufferedReader().use { reader ->
                val out = StringBuilder()
                val buffer = CharArray(8192)
                var total = 0
                while (true) {
                    val read = reader.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_README_BYTES) error("README is too large")
                    out.append(buffer, 0, read)
                }
                out.toString()
            }
        } finally {
            conn.disconnect()
        }
    }
}

@Composable
fun ReadmePreviewDialog(
    title: String,
    readmeUrl: String,
    onDismiss: () -> Unit
) {
    var content by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(readmeUrl) {
        coroutineScope.launch {
            isLoading = true
            error = null
            try {
                val text = withContext(Dispatchers.IO) { fetchReadmeText(readmeUrl) }
                content = text
            } catch (e: Exception) {
                error = context.getString(R.string.cascade_readme_failed, e.message)
            } finally {
                isLoading = false
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.82f),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cascade_close))
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (isLoading) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = ClaudeTerracotta)
                        }
                    } else if (error != null) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(text = error ?: stringResource(R.string.cascade_error), color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                        }
                    } else if (!content.isNullOrBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                        ) {
                            MarkdownContent(content = content ?: "")
                        }
                    }
                }
            }
        }
    }
}
