package com.example.ui.components

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.view.ViewGroup
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.ui.WebLauncherViewModel
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.net.URLEncoder

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebViewContainerView(
    url: String,
    viewModel: WebLauncherViewModel,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var webView: WebView? by remember { mutableStateOf(null) }
    var currentUrl by remember { mutableStateOf(url) }
    var pageTitle by remember { mutableStateOf("") }
    var loadProgress by remember { mutableStateOf(0) }
    var isPageLoading by remember { mutableStateOf(false) }

    // Security warning state for standard HTTP non-encrypted connections
    val isInsecureHttp = remember(currentUrl) {
        currentUrl.startsWith("http://")
    }
    var showSecurityPrompt by remember { mutableStateOf(isInsecureHttp) }
    var allowedInsecureUrl by remember { mutableStateOf("") }

    // Favorites bookmark status
    var isPageBookmarked by remember { mutableStateOf(false) }
    var editUrlText by remember { mutableStateOf(url) }

    // Ad Blocking and Desktop Mode States
    var isAdBlockEnabled by remember { mutableStateOf(true) }
    var isDesktopModeEnabled by remember { mutableStateOf(false) }
    var showOptionsMenu by remember { mutableStateOf(false) }

    fun isAdUrl(checkUrl: String): Boolean {
        val host = try { Uri.parse(checkUrl).host ?: "" } catch (e: Exception) { "" }
        if (host.isEmpty()) return false
        val adDomains = listOf(
            "doubleclick.net", "googleads", "googlesyndication.com", "adservice.google",
            "adsystem.com", "adnxs.com", "pubmatic.com", "scorecardresearch.com",
            "adskeeper.com", "mgid.com", "outbrain.com", "taboola.com", "popads.net",
            "onclickads.net", "exoclick.com", "adsterra.com", "propellerads.com",
            "adexchange", "analytics-google", "google-analytics.com", "trafficjunky",
            "servedbyadbutler.com", "criteo.com", "zebestof.com", "rubiconproject.com",
            "adform.net", "yieldlab.net", "smartadserver.com", "exponential.com"
        )
        return adDomains.any { host.contains(it, ignoreCase = true) }
    }

    LaunchedEffect(isDesktopModeEnabled) {
        webView?.let { web ->
            web.settings.apply {
                if (isDesktopModeEnabled) {
                    userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
                    useWideViewPort = true
                    loadWithOverviewMode = true
                } else {
                    userAgentString = null // reverts to default mobile representation
                    useWideViewPort = true
                    loadWithOverviewMode = true
                }
            }
            web.reload()
        }
    }

    fun handleUrlInput(input: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return "https://www.google.com"
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return trimmed
        }
        val hasDot = trimmed.contains(".") && !trimmed.contains(" ")
        if (hasDot) {
            return "https://$trimmed"
        }
        return try {
            "https://www.google.com/search?q=${URLEncoder.encode(trimmed, "UTF-8")}"
        } catch (e: Exception) {
            "https://www.google.com/search?q=$trimmed"
        }
    }

    LaunchedEffect(currentUrl) {
        isPageBookmarked = viewModel.checkIsFavorite(currentUrl)
        editUrlText = currentUrl
    }

    // Intercept physical device back operations
    BackHandler(enabled = true) {
        if (webView?.canGoBack() == true) {
            webView?.goBack()
        } else {
            onClose()
        }
    }

    Scaffold(
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 4.dp, start = 8.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Back Navigation
                    IconButton(
                        onClick = { webView?.goBack() },
                        enabled = webView?.canGoBack() == true,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Go Back",
                            modifier = Modifier.size(20.dp),
                            tint = if (webView?.canGoBack() == true) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        )
                    }

                    // Forward Navigation
                    IconButton(
                        onClick = { webView?.goForward() },
                        enabled = webView?.canGoForward() == true,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Go Forward",
                            modifier = Modifier.size(20.dp),
                            tint = if (webView?.canGoForward() == true) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        )
                    }

                    // Home Button (Closes browser and returns to main app dashboard)
                    IconButton(
                        onClick = { onClose() },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Home,
                            contentDescription = "Return Home",
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    // Rounded Elegant Address Bar (Pill/Capsule just like Chrome)
                    val keyboardController = LocalSoftwareKeyboardController.current
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // SSL Security Lock Indicator
                            Icon(
                                imageVector = if (currentUrl.startsWith("https://")) Icons.Default.Lock else Icons.Default.Warning,
                                contentDescription = if (currentUrl.startsWith("https://")) "Secure HTTPS Connection" else "Insecure HTTP Warning",
                                tint = if (currentUrl.startsWith("https://")) Color(0xFF4CAF50) else Color(0xFFE53935),
                                modifier = Modifier.size(16.dp)
                            )

                            Spacer(modifier = Modifier.width(6.dp))

                            // Editable Custom URL Input box
                            androidx.compose.foundation.text.BasicTextField(
                                value = editUrlText,
                                onValueChange = { editUrlText = it },
                                cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(vertical = 4.dp),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Go
                                ),
                                keyboardActions = KeyboardActions(
                                    onGo = {
                                        keyboardController?.hide()
                                        val resolvedUrl = handleUrlInput(editUrlText)
                                        currentUrl = resolvedUrl
                                        webView?.loadUrl(resolvedUrl)
                                    }
                                ),
                                decorationBox = { innerTextField ->
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        if (editUrlText.isEmpty()) {
                                            Text(
                                                text = "Search or type URL",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        innerTextField()
                                    }
                                }
                            )

                            Spacer(modifier = Modifier.width(4.dp))

                            // Action Button inside address bar (Spinner if loading, Refresh otherwise)
                            if (isPageLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                IconButton(
                                    onClick = {
                                        keyboardController?.hide()
                                        val resolvedUrl = handleUrlInput(editUrlText)
                                        currentUrl = resolvedUrl
                                        webView?.loadUrl(resolvedUrl)
                                    },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Reload Page",
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // More Settings Options Menu (Triple Dot) - Ad Block, Desktop site, Bookmarks, and Share
                    Box {
                        IconButton(
                            onClick = { showOptionsMenu = true },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "More Options",
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        DropdownMenu(
                            expanded = showOptionsMenu,
                            onDismissRequest = { showOptionsMenu = false }
                        ) {
                            // Ad Blocker Toggle
                            DropdownMenuItem(
                                text = { Text("Ad Blocker", style = MaterialTheme.typography.bodyMedium) },
                                onClick = {
                                    isAdBlockEnabled = !isAdBlockEnabled
                                    showOptionsMenu = false
                                    webView?.reload()
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Shield,
                                        contentDescription = "Ad Blocker Logo",
                                        tint = if (isAdBlockEnabled) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                trailingIcon = {
                                    Switch(
                                        checked = isAdBlockEnabled,
                                        onCheckedChange = {
                                            isAdBlockEnabled = it
                                            showOptionsMenu = false
                                            webView?.reload()
                                        },
                                        modifier = Modifier.scale(0.8f)
                                    )
                                }
                            )

                            // Desktop Site Toggle
                            DropdownMenuItem(
                                text = { Text("Desktop Site", style = MaterialTheme.typography.bodyMedium) },
                                onClick = {
                                    isDesktopModeEnabled = !isDesktopModeEnabled
                                    showOptionsMenu = false
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Computer,
                                        contentDescription = "Desktop Site Logo",
                                        tint = if (isDesktopModeEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                trailingIcon = {
                                    Checkbox(
                                        checked = isDesktopModeEnabled,
                                        onCheckedChange = {
                                            isDesktopModeEnabled = it
                                            showOptionsMenu = false
                                        },
                                        modifier = Modifier.scale(0.8f)
                                    )
                                }
                            )

                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                            // Bookmark Toggle
                            DropdownMenuItem(
                                text = { Text(if (isPageBookmarked) "Unbookmark Page" else "Bookmark Page", style = MaterialTheme.typography.bodyMedium) },
                                onClick = {
                                    showOptionsMenu = false
                                    coroutineScope.launch {
                                        val favTitle = pageTitle.ifEmpty { currentUrl }
                                        isPageBookmarked = !isPageBookmarked
                                        if (isPageBookmarked) {
                                            viewModel.addFavorite(currentUrl, favTitle)
                                        } else {
                                            viewModel.removeFavorite(currentUrl)
                                        }
                                    }
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isPageBookmarked) Icons.Default.Star else Icons.Default.StarBorder,
                                        contentDescription = "Bookmark Logo",
                                        tint = if (isPageBookmarked) Color(0xFFFFD700) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            )

                            // Share Link
                            DropdownMenuItem(
                                text = { Text("Share Link", style = MaterialTheme.typography.bodyMedium) },
                                onClick = {
                                    showOptionsMenu = false
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, currentUrl)
                                        putExtra(Intent.EXTRA_SUBJECT, pageTitle)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.share_text)))
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Share,
                                        contentDescription = "Share Logo",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            )
                        }
                    }
                }

                // Infinite/progress loading bar block in fixed-height container to prevent layout vertical shifts
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    if (isPageLoading) {
                        LinearProgressIndicator(
                            progress = { loadProgress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = Color.Transparent,
                        )
                    }
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentAlignment = Alignment.Center
        ) {
            // Initial load trigger to prevent infinite recomposition loops that cause app exits
            var initialLoadDone by remember { mutableStateOf(false) }
            LaunchedEffect(webView) {
                if (webView != null && !initialLoadDone) {
                    if (!showSecurityPrompt) {
                        webView?.loadUrl(url)
                        initialLoadDone = true
                    }
                }
            }

            // Render WebView with Javascript, cookies, DOM Storage, and database support enabled
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = true
                            builtInZoomControls = true
                            displayZoomControls = false

                            // Programmatic initial desktop mode configuration
                            if (isDesktopModeEnabled) {
                                userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
                                useWideViewPort = true
                                loadWithOverviewMode = true
                            } else {
                                userAgentString = null
                                useWideViewPort = true
                                loadWithOverviewMode = true
                            }
                        }

                        // Set Download Listener to process webpage downloads safely through DownloadManager
                        setDownloadListener { downloadUrl, userAgent, contentDisposition, mimetype, contentLength ->
                            try {
                                val request = DownloadManager.Request(Uri.parse(downloadUrl)).apply {
                                    setMimeType(mimetype)
                                    addRequestHeader("User-Agent", userAgent)
                                    setDescription("Downloading file...")
                                    val fileName = URLUtil.guessFileName(downloadUrl, contentDisposition, mimetype)
                                    setTitle(fileName)
                                    setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                                }
                                val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                                dm.enqueue(request)
                                Toast.makeText(ctx, "Download started...", Toast.LENGTH_SHORT).show()
                            } catch (e: Exception) {
                                try {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl))
                                    ctx.startActivity(intent)
                                } catch (ex: Exception) {
                                    Toast.makeText(ctx, "Download failed: ${e.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                super.onPageStarted(view, url, favicon)
                                url?.let {
                                    currentUrl = it
                                    isPageLoading = true
                                    loadProgress = 10
                                }
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                isPageLoading = false
                                loadProgress = 100
                                url?.let { currentUrl ->
                                    val title = view?.title ?: currentUrl
                                    pageTitle = title
                                    viewModel.saveToHistory(currentUrl, title)
                                }

                                // CSS Ad-block hidden classes injection
                                if (isAdBlockEnabled) {
                                    val cssSelectors = "[class*='sub-banner'], [class*='ad-box'], [id*='google_ads'], [class*='google_ads'], [class*='adsbygoogle'], iframe[src*='googleads']"
                                    val jsInject = """
                                        (function() {
                                            var style = document.createElement('style');
                                            style.type = 'text/css';
                                            style.innerHTML = "$cssSelectors { display: none !important; height: 0px !important; width: 0px !important; visibility: hidden !important; opacity: 0 !important; pointer-events: none !important; }";
                                            document.head.appendChild(style);
                                            
                                            // Direct iframe elements removal search
                                            var frames = document.getElementsByTagName('iframe');
                                            for (var i = 0; i < frames.length; i++) {
                                                var s = frames[i].src || '';
                                                if (s.indexOf('googleads') !== -1 || s.indexOf('doubleclick') !== -1 || s.indexOf('adservice') !== -1) {
                                                    frames[i].style.display = 'none';
                                                    frames[i].remove();
                                                }
                                            }
                                        })();
                                    """.trimIndent()
                                    view?.evaluateJavascript(jsInject, null)
                                }
                            }

                            // Block ad resources using shouldInterceptRequest
                            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                                val reqUrl = request?.url?.toString() ?: ""
                                if (isAdBlockEnabled && isAdUrl(reqUrl)) {
                                    return WebResourceResponse(
                                        "text/plain",
                                        "UTF-8",
                                        ByteArrayInputStream("".toByteArray())
                                    )
                                }
                                return super.shouldInterceptRequest(view, request)
                            }

                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val loadUrl = request?.url?.toString() ?: ""
                                if (loadUrl.startsWith("http://") || loadUrl.startsWith("https://")) {
                                    return false
                                }
                                // Handle other system custom protocols (whatsapp://, market://, mailto:, etc)
                                try {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(loadUrl))
                                    context.startActivity(intent)
                                    return true
                                } catch (e: Exception) {
                                    return true
                                }
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                super.onProgressChanged(view, newProgress)
                                loadProgress = newProgress
                            }

                            override fun onReceivedTitle(view: WebView?, title: String?) {
                                super.onReceivedTitle(view, title)
                                title?.let { pageTitle = it }
                            }
                        }
                    }
                },
                update = { view ->
                    webView = view
                },
                modifier = Modifier.fillMaxSize()
            )

            // Warning dialog about security lock for un-encrypted URLs
            if (showSecurityPrompt) {
                AlertDialog(
                    onDismissRequest = {
                        // User dismissed, go back or exit Webview
                        showSecurityPrompt = false
                        onClose()
                    },
                    title = {
                        Text(
                            text = stringResource(R.string.warning_title),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                    },
                    text = {
                        Text(text = stringResource(R.string.insecure_warning))
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                showSecurityPrompt = false
                                webView?.loadUrl(currentUrl)
                                initialLoadDone = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text(text = stringResource(R.string.open_label))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            showSecurityPrompt = false
                            onClose()
                        }) {
                            Text(text = stringResource(R.string.cancel_label))
                        }
                    }
                )
            }
        }
    }
}
