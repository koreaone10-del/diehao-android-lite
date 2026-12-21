package com.agenthub.diehao.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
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
import com.agenthub.diehao.billing.BillingConfig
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
        mutableStateOf(
            repository.loadLastSelectedId()?.takeIf { id -> accounts.any { it.id == id } }
                ?: accounts.firstOrNull()?.id
        )
    }
    var isPro by remember { mutableStateOf(repository.isProUnlocked()) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddEditDialog by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<AccountItem?>(null) }
    var showDetailsSheet by remember { mutableStateOf(false) }
    var showCookieImportDialog by remember { mutableStateOf(false) }
    var showProDialog by remember { mutableStateOf(false) }

    var pageProgress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }
    var isolatedActive by remember { mutableStateOf(ProfileWebViewManager.isMultiProfileSupported) }

    // Warm WebView pool: keeps every isolated account alive in memory for instant zero-reload switching
    val webViewPool = remember { mutableMapOf<String, WebView>() }
    var containerView by remember { mutableStateOf<FrameLayout?>(null) }

    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        pendingFileCallback?.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
        pendingFileCallback = null
    }

    val activeAccount = accounts.firstOrNull { it.id == activeId } ?: accounts.firstOrNull()

    DisposableEffect(Unit) {
        onDispose {
            webViewPool.values.forEach { wv ->
                runCatching {
                    wv.stopLoading()
                    wv.destroy()
                }
            }
            webViewPool.clear()
        }
    }

    LaunchedEffect(activeAccount?.id) {
        activeAccount?.id?.let { repository.saveLastSelectedId(it) }
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "$label تم النسخ", Toast.LENGTH_SHORT).show()
    }

    fun tryOpenAddAccount() {
        if (!isPro && accounts.size >= BillingConfig.MAX_FREE_ACCOUNTS) {
            showProDialog = true
        } else {
            editingAccount = null
            showAddEditDialog = true
        }
    }

    fun poolKeyFor(acc: AccountItem): String = "${acc.id}_${acc.desktopMode}_${acc.timezoneOverride}"

    fun getOrCreateWebView(ctx: Context, acc: AccountItem): WebView {
        val key = poolKeyFor(acc)
        webViewPool[key]?.let { return it }

        // Remove stale WebView variants for the same account ID (e.g. UA or TZ changed)
        val staleKeys = webViewPool.keys.filter { it.startsWith("${acc.id}_") && it != key }
        staleKeys.forEach { oldKey ->
            webViewPool.remove(oldKey)?.let { oldWv ->
                containerView?.removeView(oldWv)
                oldWv.destroy()
            }
        }

        val wv = WebView(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            isolatedActive = ProfileWebViewManager.applyIsolatedProfile(this, acc)
            ProfileWebViewManager.configureSettings(this, acc.desktopMode)
            ProfileWebViewManager.attachTimezoneOverride(this, acc.timezoneOverride)

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    if (view?.visibility == View.VISIBLE) {
                        pageProgress = newProgress
                    }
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
                    if (view?.visibility == View.VISIBLE) isLoading = true
                    ProfileWebViewManager.buildTimezoneOverrideScript(acc.timezoneOverride)?.let { js ->
                        view?.evaluateJavascript(js, null)
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    if (view?.visibility == View.VISIBLE) isLoading = false
                    ProfileWebViewManager.buildTimezoneOverrideScript(acc.timezoneOverride)?.let { js ->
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

            loadUrl(acc.url)
        }

        webViewPool[key] = wv
        return wv
    }

    val activeWebView = activeAccount?.let { webViewPool[poolKeyFor(it)] }

    BackHandler(enabled = activeWebView?.canGoBack() == true) {
        activeWebView?.goBack()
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

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.width(305.dp)) {
                Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Muse Multi", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                Spacer(Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isPro) Color(0xFFD97706) else MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        if (isPro) "PRO" else "${accounts.size}/${BillingConfig.MAX_FREE_ACCOUNTS}",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isPro) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                if (ProfileWebViewManager.isMultiProfileSupported)
                                    "Multi-Profile Isolation: Active"
                                else
                                    "Standard WebView Mode",
                                fontSize = 11.sp,
                                color = if (ProfileWebViewManager.isMultiProfileSupported) Color(0xFF059669) else Color(0xFFD97706)
                            )
                        }
                        IconButton(onClick = { tryOpenAddAccount() }) {
                            Icon(Icons.Default.AddCircle, contentDescription = "Add account")
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("ابحث عن حساب...", fontSize = 13.sp) },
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
                            val isWarm = webViewPool.containsKey(poolKeyFor(acc))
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
                                            if (isWarm) {
                                                Spacer(Modifier.width(5.dp))
                                                Box(
                                                    modifier = Modifier
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(Color(0xFF10B981))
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

                    if (!isPro) {
                        Spacer(Modifier.height(6.dp))
                        FilledTonalButton(
                            onClick = { showProDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.WorkspacePremium, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color(0xFFD97706))
                            Spacer(Modifier.width(6.dp))
                            Text("فتح حسابات غير محدودة (${BillingConfig.REQUIRED_AMOUNT_DISPLAY})", fontSize = 11.sp)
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
                            Text("تصدير", fontSize = 12.sp)
                        }
                        Button(
                            onClick = { tryOpenAddAccount() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("حساب جديد", fontSize = 12.sp)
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
                                    activeAccount?.name ?: "Muse Multi",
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
                            Icon(Icons.Default.Info, contentDescription = "Details")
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
                        Button(onClick = { tryOpenAddAccount() }) {
                            Text("إضافة أول حساب معزول")
                        }
                    }
                } else {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            FrameLayout(ctx).also { frame ->
                                containerView = frame
                            }
                        },
                        update = { frame ->
                            val targetWv = getOrCreateWebView(frame.context, activeAccount)
                            if (targetWv.parent == null) {
                                frame.addView(targetWv)
                            }
                            for (i in 0 until frame.childCount) {
                                val child = frame.getChildAt(i)
                                child.visibility = if (child === targetWv) View.VISIBLE else View.GONE
                            }
                        }
                    )
                }
            }
        }
    }

    if (showProDialog) {
        ProUpgradeDialog(
            usedTxIds = repository.getUsedTxIds(),
            onCopyAddress = { copyToClipboard("USDT TRC20 Wallet", it) },
            onUnlocked = { txId, amount ->
                repository.unlockProWithTx(txId)
                isPro = true
                showProDialog = false
                Toast.makeText(
                    context,
                    "تم تأكيد دفع ${"%.2f".format(amount)} USDT وتفعيل Pro!",
                    Toast.LENGTH_LONG
                ).show()
            },
            onDismiss = { showProDialog = false }
        )
    }

    if (showDetailsSheet && activeAccount != null) {
        ModalBottomSheet(onDismissRequest = { showDetailsSheet = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("تفاصيل الحساب", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("الاسم: ${activeAccount.name} (${activeAccount.platform.label})")
                Text("الوضع: ${if (isolatedActive) "عزل MULTI_PROFILE حقيقي" else "WebView عادي"}")
                Text("الرابط: ${activeAccount.url}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("المنطقة الزمنية: ${activeAccount.timezoneOverride.ifBlank { "الافتراضية" }}")
                Text("حالة الخطة: ${if (isPro) "PRO (مفعّل)" else "مجانية (${accounts.size}/${BillingConfig.MAX_FREE_ACCOUNTS})"}")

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
                        Text(if (activeAccount.isPinned) "إلغاء التثبيت" else "تثبيت")
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val cookies = ProfileWebViewManager.getCookieString(activeAccount, activeAccount.url)
                            if (cookies.isNotBlank()) copyToClipboard("Cookie", cookies)
                            else Toast.makeText(context, "لا توجد كوكيز بعد", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Text("نسخ Cookie")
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
                        Text("استيراد Cookie")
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
                        Text(if (activeAccount.desktopMode) "وضع الهاتف" else "وضع الكمبيوتر")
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
                        Text("تعديل")
                    }
                    Button(
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                        onClick = {
                            val staleKeys = webViewPool.keys.filter { it.startsWith("${activeAccount.id}_") }
                            staleKeys.forEach { k ->
                                webViewPool.remove(k)?.let { wv ->
                                    containerView?.removeView(wv)
                                    wv.destroy()
                                }
                            }
                            ProfileWebViewManager.deleteProfile(activeAccount)
                            val updated = accounts.filterNot { it.id == activeAccount.id }
                            accounts = updated
                            repository.saveAccounts(updated)
                            activeId = updated.firstOrNull()?.id
                            showDetailsSheet = false
                        }
                    ) {
                        Text("حذف")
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
            title = { Text("استيراد Cookies (Header / JSON / Netscape)") },
            text = {
                OutlinedTextField(
                    value = rawCookie,
                    onValueChange = { rawCookie = it },
                    label = { Text("الصق الكوكيز هنا") },
                    modifier = Modifier.fillMaxWidth().height(130.dp)
                )
            },
            confirmButton = {
                Button(onClick = {
                    val count = ProfileWebViewManager.setCookiesFlexible(activeAccount, activeAccount.url, rawCookie)
                    Toast.makeText(
                        context,
                        if (count > 0) "تم استيراد $count كوكيز" else "لم يتم العثور على كوكيز صالحة",
                        Toast.LENGTH_SHORT
                    ).show()
                    if (count > 0) activeWebView?.reload()
                    showCookieImportDialog = false
                }) {
                    Text("تطبيق وإعادة تحميل")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCookieImportDialog = false }) { Text("إلغاء") }
            }
        )
    }

    if (showAddEditDialog) {
        val target = editingAccount
        var name by remember { mutableStateOf(target?.name ?: "muse-${accounts.size + 1}") }
        var selectedPlatform by remember { mutableStateOf(target?.platform ?: PlatformType.MUSE) }
        var url by remember { mutableStateOf(target?.url ?: selectedPlatform.defaultUrl) }
        var timezone by remember { mutableStateOf(target?.timezoneOverride ?: "America/Los_Angeles") }
        var note by remember { mutableStateOf(target?.note ?: "") }

        AlertDialog(
            onDismissRequest = { showAddEditDialog = false },
            title = { Text(if (target == null) "إضافة حساب معزول جديد" else "تعديل الحساب") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("اسم الحساب") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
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
                        label = { Text("الرابط") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = timezone,
                        onValueChange = { timezone = it },
                        label = { Text("المنطقة الزمنية (مثال: America/Los_Angeles)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TimezonePresets.options.take(3).forEach { (tz, label) ->
                            AssistChip(
                                onClick = { timezone = tz },
                                label = { Text(label, fontSize = 10.sp) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("ملاحظة (اختياري)") },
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
                            name = name.ifBlank { "muse-${accounts.size + 1}" },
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
                    Text("حفظ")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddEditDialog = false }) { Text("إلغاء") }
            }
        )
    }
}
