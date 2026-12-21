```kotlin
package com.agenthub.diehao.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.agenthub.diehao.data.AccountRepository
import com.agenthub.diehao.model.AccountItem
import com.agenthub.diehao.model.PlatformType
import com.agenthub.diehao.model.TimezonePresets
import com.agenthub.diehao.webview.ProfileWebViewManager
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(repository: AccountRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    var accounts by remember { mutableStateOf(repository.loadAccounts()) }
    var activeId by remember {
        mutableStateOf(repository.loadLastSelectedId()?.takeIf { id -> accounts.any { it.id == id } } ?: accounts.firstOrNull()?.id)
    }
    var searchQuery by remember { mutableStateOf("") }
    var showAddEditDialog by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<AccountItem?>(null) }
    var showDetailsSheet by remember { mutableStateOf(false) }
    var showCookieImportDialog by remember { mutableStateOf(false) }

    var pageProgress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }
    var isolatedActive by remember { mutableStateOf(ProfileWebViewManager.isMultiProfileSupported) }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }

    // File chooser support for image/video uploads in AI chats
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        pendingFileCallback?.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
        pendingFileCallback = null
    }

    val activeAccount = accounts.firstOrNull { it.id == activeId } ?: accounts.firstOrNull()

    LaunchedEffect(activeAccount?.id) {
        activeAccount?.id?.let { repository.saveLastSelectedId(it) }
    }

    val filteredAccounts = remember(accounts, searchQuery) {
        val base = if (searchQuery.isBlank()) accounts else {
            accounts.filter {
                it.name.contains(searchQuery, ignoreCase = true) ||
                    it.platform.label.contains(searchQuery, ignoreCase = true) ||
                    it.note.contains(searchQuery, ignoreCase = true)
            }
        }
        base.sortedWith(compareByDescending<AccountItem> { it.isPinned }.thenBy { it.createdAt })
    }

    BackHandler(enabled = activeWebView?.canGoBack() == true) {
        activeWebView?.goBack()
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.width(300.dp)) {
                Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Diehao Lite", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text(
                                if (ProfileWebViewManager.isMultiProfileSupported)
                                    "Multi-Profile Isolation: Active"
                                else
                                    "Legacy WebView Mode",
                                fontSize = 11.sp,
                                color = if (ProfileWebViewManager.isMultiProfileSupported) Color(0xFF059669) else Color(0xFFD97706)
                            )
                        }
                        IconButton(onClick = {
                            editingAccount = null
                            showAddEditDialog = true
                        }) {
                            Icon(Icons.Default.AddCircle, contentDescription = "Add account")
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search accounts...", fontSize = 13.sp) },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(Modifier.height(10.dp))

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filteredAccounts, key = { it.id }) { acc ->
                            val selected = acc.id == activeAccount?.id
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        activeId = acc.id
                                        scope.launch { drawerState.close() }
                                    },
                                color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(Color(acc.platform.badgeColorHex)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            acc.platform.label.take(1).uppercase(),
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                acc.name,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                fontSize = 14.sp
                                            )
                                            if (acc.isPinned) {
                                                Spacer(Modifier.width(4.dp))
                                                Icon(
                                                    Icons.Default.PushPin,
                                                    contentDescription = "Pinned",
                                                    modifier = Modifier.size(13.dp),
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        Text(
                                            "${acc.platform.label} · ${acc.timezoneOverride.ifBlank { "System TZ" }}",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { copyToClipboard("Accounts JSON", repository.exportJson(accounts)) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Export", fontSize = 12.sp)
                        }
                        Button(
                            onClick = {
                                editingAccount = null
                                showAddEditDialog = true
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (isolatedActive) Color(0xFF10B981) else Color(0xFFF59E0B))
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    activeAccount?.name ?: "Diehao Lite",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            activeAccount?.let {
                                Text(
                                    "${it.platform.label} · ${it.timezoneOverride.ifBlank { "System" }}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "Accounts")
                        }
                    },
                    actions = {
                        IconButton(onClick = { activeWebView?.reload() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                        }
                        IconButton(onClick = { showDetailsSheet = true }) {
                            Icon(Icons.Default.Info, contentDescription = "Account Details")
                        }
                    }
                )
            }
        ) { padding ->
            Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                if (isLoading && pageProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { pageProgress / 100f },
                        modifier = Modifier.fillMaxWidth().height(2.dp)
                    )
                }

                if (activeAccount == null) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Button(onClick = {
                            editingAccount = null
                            showAddEditDialog = true
                        }) {
                            Text("Add your first account")
                        }
                    }
                } else {
                    key(activeAccount.id, activeAccount.desktopMode) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    isolatedActive = ProfileWebViewManager.applyIsolatedProfile(this, activeAccount)
                                    ProfileWebViewManager.configureSettings(this, activeAccount.desktopMode)

                                    webChromeClient = object : WebChromeClient() {
                                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                            pageProgress = newProgress
                                        }

                                        override fun onShowFileChooser(
                                            webView: WebView?,
                                            filePathCallback: ValueCallback<Array<Uri>>?,
                                            fileChooserParams: FileChooserParams?
                                        ): Boolean {
                                            pendingFileCallback?.onReceiveValue(null)
                                            pendingFileCallback = filePathCallback
                                            fileChooserLauncher.launch("*/*")
                                            return true
                                        }
                                    }

                                    webViewClient = object : WebViewClient() {
                                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                            isLoading = true
                                            ProfileWebViewManager.buildTimezoneOverrideScript(activeAccount.timezoneOverride)?.let { js ->
                                                view?.evaluateJavascript(js, null)
                                            }
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            isLoading = false
                                            ProfileWebViewManager.buildTimezoneOverrideScript(activeAccount.timezoneOverride)?.let { js ->
                                                view?.evaluateJavascript(js, null)
                                            }
                                        }

                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: WebResourceRequest?
                                        ): Boolean {
                                            val uri = request?.url ?: return false
                                            val scheme = uri.scheme?.lowercase() ?: return false
                                            if (scheme == "http" || scheme == "https") return false
                                            return runCatching {
                                                ctx.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                                true
                                            }.getOrDefault(false)
                                        }
                                    }

                                    loadUrl(activeAccount.url)
                                    activeWebView = this
                                }
                            },
                            update = { webView ->
                                activeWebView = webView
                            }
                        )
                    }
                }
            }
        }
    }

    if (showDetailsSheet && activeAccount != null) {
        ModalBottomSheet(onDismissRequest = { showDetailsSheet = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Account Details", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("Name: ${activeAccount.name} (${activeAccount.platform.label})")
                Text("Mode: ${if (isolatedActive) "Isolated MULTI_PROFILE WebView" else "Standard WebView"}")
                Text("URL: ${activeAccount.url}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Timezone override: ${activeAccount.timezoneOverride.ifBlank { "System default" }}")
                Text("Proxy route: ${activeAccount.proxyLabel}")
                if (activeAccount.note.isNotBlank()) {
                    Text("Notes: ${activeAccount.note}", fontSize = 12.sp)
                }

                HorizontalDivider()

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val updated = accounts.map {
                                if (it.id == activeAccount.id) it.copy(isPinned = !it.isPinned) else it
                            }
                            accounts = updated
                            repository.saveAccounts(updated)
                        }
                    ) {
                        Text(if (activeAccount.isPinned) "Unpin" else "Pin")
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val cookies = ProfileWebViewManager.getCookieString(activeAccount, activeAccount.url)
                            if (cookies.isNotBlank()) copyToClipboard("Cookie", cookies)
                            else Toast.makeText(context, "No cookies found yet", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Text("Copy Cookie")
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            showDetailsSheet = false
                            showCookieImportDialog = true
                        }
                    ) {
                        Text("Import Cookie")
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val updated = accounts.map {
                                if (it.id == activeAccount.id) it.copy(desktopMode = !it.desktopMode) else it
                            }
                            accounts = updated
                            repository.saveAccounts(updated)
                            showDetailsSheet = false
                        }
                    ) {
                        Text(if (activeAccount.desktopMode) "Mobile UA" else "Desktop UA")
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            editingAccount = activeAccount
                            showDetailsSheet = false
                            showAddEditDialog = true
                        }
                    ) {
                        Text("Edit Account")
                    }
                    Button(
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                        onClick = {
                            ProfileWebViewManager.deleteProfile(activeAccount)
                            val updated = accounts.filterNot { it.id == activeAccount.id }
                            accounts = updated
                            repository.saveAccounts(updated)
                            activeId = updated.firstOrNull()?.id
                            showDetailsSheet = false
                        }
                    ) {
                        Text("Delete")
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showCookieImportDialog && activeAccount != null) {
        var rawCookie by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCookieImportDialog = false },
            title = { Text("Import Cookies") },
            text = {
                OutlinedTextField(
                    value = rawCookie,
                    onValueChange = { rawCookie = it },
                    label = { Text("key1=val1; key2=val2") },
                    modifier = Modifier.fillMaxWidth().height(120.dp)
                )
            },
            confirmButton = {
                Button(onClick = {
                    val ok = ProfileWebViewManager.setCookieString(activeAccount, activeAccount.url, rawCookie)
                    Toast.makeText(context, if (ok) "Cookies applied" else "Failed", Toast.LENGTH_SHORT).show()
                    activeWebView?.reload()
                    showCookieImportDialog = false
                }) {
                    Text("Apply & Reload")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCookieImportDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddEditDialog) {
        val target = editingAccount
        var name by remember { mutableStateOf(target?.name ?: "account-${accounts.size + 1}") }
        var selectedPlatform by remember { mutableStateOf(target?.platform ?: PlatformType.MUSE) }
        var url by remember { mutableStateOf(target?.url ?: selectedPlatform.defaultUrl) }
        var timezone by remember { mutableStateOf(target?.timezoneOverride ?: "America/Los_Angeles") }
        var note by remember { mutableStateOf(target?.note ?: "") }

        AlertDialog(
            onDismissRequest = { showAddEditDialog = false },
            title = { Text(if (target == null) "Add Isolated Account" else "Edit Account") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Account name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    // Quick platform row
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(PlatformType.MUSE, PlatformType.CHATGPT, PlatformType.CLAUDE, PlatformType.GEMINI).forEach { p ->
                            FilterChip(
                                selected = selectedPlatform == p,
                                onClick = {
                                    selectedPlatform = p
                                    url = p.defaultUrl
                                },
                                label = { Text(p.label, fontSize = 10.sp) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("Target URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = timezone,
                        onValueChange = { timezone = it },
                        label = { Text("Timezone (e.g. America/Los_Angeles)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TimezonePresets.options.take(3).forEach { (tz, _) ->
                            AssistChip(
                                onClick = { timezone = tz },
                                label = { Text(tz.substringAfter("/"), fontSize = 10.sp) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Notes (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val cleanUrl = if (url.startsWith("http")) url else "https://$url"
                    val updated = if (target == null) {
                        val newAcc = AccountItem(
                            name = name.ifBlank { "account-${accounts.size + 1}" },
                            platform = selectedPlatform,
                            url = cleanUrl,
                            timezoneOverride = timezone.trim(),
                            note = note.trim()
                        )
                        activeId = newAcc.id
                        accounts + newAcc
                    } else {
                        accounts.map {
                            if (it.id == target.id) {
                                it.copy(
                                    name = name.ifBlank { it.name },
                                    platform = selectedPlatform,
                                    url = cleanUrl,
                                    timezoneOverride = timezone.trim(),
                                    note = note.trim()
                                )
                            } else it
                        }
                    }
                    accounts = updated
                    repository.saveAccounts(updated)
                    showAddEditDialog = false
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddEditDialog = false }) { Text("Cancel") }
            }
        )
    }
}
```
