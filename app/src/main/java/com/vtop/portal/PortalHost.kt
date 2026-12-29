package com.vtop.portal

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vtop.network.VtopClient
import com.vtop.utils.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale

private const val VTOP_BASE = "https://vtop.vitap.ac.in"
private const val TAG = "PORTAL_HOST"

private const val AUTHENTICATED_CHECK_JS =
    "!location.pathname.startsWith('/vtop/login') && !!document.querySelector('a[data-url]')"

private const val ACTIVITY_MONITOR_JS = """
(function() {
  if (window.__vtopActivity) return;
  window.__vtopActivity = true;
  let probing = 0;
  function landed(url, status) {
    if (location.pathname.startsWith('/vtop/login')) return;
    try {
      if (url && new URL(url).pathname.startsWith('/vtop/login')) {
        window.AndroidInterface.notifySessionExpired();
        return;
      }
    } catch (_) { return; }
    if (originalFetch && (status === 401 || status === 403 || status === 404) && Date.now() - probing > 10000) {
      probing = Date.now();
      originalFetch.call(window, '/vtop/content', {credentials: 'same-origin'})
        .then(function(response) { landed(response.url, 0); }, function() {});
    }
  }
  const originalFetch = window.fetch;
  if (originalFetch) window.fetch = function() {
    try {
      const result = originalFetch.apply(this, arguments);
      result.then(function(response) { landed(response.url, response.status); }, function() {});
      return result;
    } catch (error) { throw error; }
  };
  const open = XMLHttpRequest.prototype.open;
  const send = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.open = function() {
    return open.apply(this, arguments);
  };
  XMLHttpRequest.prototype.send = function() {
    this.addEventListener('loadend', function() { landed(this.responseURL, this.status); }, {once: true});
    return send.apply(this, arguments);
  };
})();
"""

private fun buildPreferencesJs(dark: Boolean, desktop: Boolean): String {
    val darkBlock = if (dark) {
        """
        if (!document.getElementById('vtop-dark-style')) {
          const style = document.createElement('style');
          style.id = 'vtop-dark-style';
          style.textContent = 'html { filter: invert(1) hue-rotate(180deg) !important; background-color: #000 !important; } img, video, [style*="background-image"], .logo, .navbar-brand, .img-circle { filter: invert(1) hue-rotate(180deg) !important; }';
          (document.head || document.documentElement).appendChild(style);
        }
        """
    } else {
        """
        const oldDark = document.getElementById('vtop-dark-style');
        if (oldDark) oldDark.remove();
        """
    }

    val viewportBlock = if (desktop) {
        """
        const viewports = document.querySelectorAll('meta[name=viewport]');
        if (viewports.length) {
          viewports.forEach(function(v) { v.setAttribute('content', 'width=1024, user-scalable=yes'); });
        } else {
          const meta = document.createElement('meta');
          meta.name = 'viewport';
          meta.content = 'width=1024, user-scalable=yes';
          (document.head || document.documentElement).appendChild(meta);
        }
        """
    } else {
        """
        document.querySelectorAll('meta[name=viewport]').forEach(function(v) {
          v.setAttribute('content', 'width=device-width, initial-scale=1');
        });
        """
    }

    return """
    (function() {
      function apply() {
        if (!document.documentElement) return;
        $darkBlock
        $viewportBlock
      }
      apply();
      if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', apply, {once: true});
      }
    })();
    """.trimIndent()
}

// Global download state decoupled from Compose lifecycle
object PortalDownloadManager {
    data class DownloadState(
        val name: String,
        val progress: Float,
        val status: String,
        val uri: Uri? = null,
        val mimeType: String = ""
    )

    private val _activeDownloads = MutableStateFlow(emptyMap<String, DownloadState>())
    val activeDownloads = _activeDownloads.asStateFlow()

    fun updateDownload(
        id: String,
        name: String,
        progress: Float,
        status: String,
        uri: Uri? = null,
        mimeType: String = ""
    ) {
        _activeDownloads.update { it + (id to DownloadState(name, progress, status, uri, mimeType)) }
    }

    fun removeDownload(id: String) {
        _activeDownloads.update { it - id }
    }
}

@Composable
fun premiumSurfaceColor(): Color =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF141414) else Color(0xFFFFFFFF)

@Composable
fun premiumBorderColor(): Color =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.08f)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PortalHost(
    activeClient: VtopClient,
    sessionKey: Int,
    desktopMode: Boolean,
    vtopThemeDark: Boolean,
    onPageLoading: (Boolean) -> Unit,
    onTitleUpdate: (String) -> Unit,
    onSessionExpired: () -> Unit
) {
    val context = LocalContext.current
    val currentDarkTheme by rememberUpdatedState(vtopThemeDark)
    val currentDesktopMode by rememberUpdatedState(desktopMode)
    val downloads by PortalDownloadManager.activeDownloads.collectAsState()

    var pdfUriToView by remember { mutableStateOf<Uri?>(null) }

    val cachedUserAgent = remember(sessionKey) {
        WebSettings.getDefaultUserAgent(context)
            .replace("; wv", "")
            .replace("Version/4.0 ", "")
    }

    val proxy = remember(activeClient, sessionKey) {
        VtopLocalProxy(activeClient, cachedUserAgent).also { it.start() }
    }
    DisposableEffect(proxy) {
        onDispose { proxy.close() }
    }

    fun isAllowedUrl(url: String?): Boolean =
        url != null && (url.startsWith(proxy.baseUrl) || url.startsWith(VTOP_BASE))

    val webView = remember(sessionKey) {
        WebView(context).apply {
            WebView.setWebContentsDebuggingEnabled(
                context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            )
            addJavascriptInterface(object : Any() {
                @Suppress("unused")
                @JavascriptInterface
                fun notifySessionExpired() {
                    Log.w(TAG, "Session expiration detected via XHR/fetch probe.")
                    post { onSessionExpired() }
                }
            }, "AndroidInterface")

            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(android.graphics.Color.TRANSPARENT)

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                cacheMode = WebSettings.LOAD_DEFAULT
                useWideViewPort = true
                loadWithOverviewMode = true
                builtInZoomControls = true
                displayZoomControls = false
                setSupportMultipleWindows(false)
                userAgentString = cachedUserAgent
                Log.i(TAG, "Final WebView UA: $userAgentString")
            }

            webChromeClient = WebChromeClient()

            setDownloadListener { url, ua, contentDisposition, mimeType, _ ->
                val upstreamUrl = url.replace(proxy.baseUrl, VTOP_BASE)
                val originalFileName = URLUtil.guessFileName(upstreamUrl, contentDisposition, mimeType)
                val downloadId = upstreamUrl.hashCode().toString()

                PortalDownloadManager.updateDownload(downloadId, originalFileName, -1f, "Starting...")

                val safeUrl = url.replace("\"", "\\\"")
                val jsCode = """
                    (function() {
                        try {
                            var targetUrl = "$safeUrl";
                            var tables = document.querySelectorAll('table');
                            var code = "COURSE";
                            if(tables.length > 0 && tables[0].querySelectorAll('tr').length > 1) {
                                code = tables[0].querySelectorAll('tr')[1].querySelectorAll('td')[1].innerText.trim();
                            }
                            if (targetUrl.indexOf("allCourseMeterialDownload") !== -1) {
                                return code + "|||ALL|||||||||";
                            }
                            var links = document.querySelectorAll('a');
                            for(var i=0; i<links.length; i++) {
                                var href = links[i].getAttribute('href');
                                if(!href) continue;
                                var match = href.match(/vtopDownload\(['"](.*?)['"]\)/);
                                if(match && targetUrl.indexOf(match[1]) !== -1) {
                                    var tr = links[i].closest('tr');
                                    if(!tr) continue;
                                    var tds = tr.querySelectorAll('td');
                                    if(tds.length >= 4 && tds[0].innerText.trim().match(/^\d+$/)) {
                                        var sl = tds[0].innerText.trim();
                                        var dtText = tds[1].innerText.trim().split('\n')[0].trim();
                                        var topic = tds[3].innerText.trim();
                                        var linkText = links[i].innerText.trim();
                                        return code + "|||" + sl + "|||" + dtText + "|||" + topic + "|||" + linkText;
                                    }
                                }
                            }
                            return code + "|||GEN|||||||||";
                        } catch(e) { return "ERROR"; }
                    })();
                """.trimIndent()

                evaluateJavascript(jsCode) { jsResult ->
                    CoroutineScope(Dispatchers.IO).launch {
                        var isSuccess = false
                        try {
                            val cleanResult = jsResult?.trim('"') ?: ""
                            val request = okhttp3.Request.Builder()
                                .url(upstreamUrl)
                                .addHeader("Referer", VTOP_BASE)
                                .addHeader("User-Agent", ua.orEmpty())
                                .build()

                            val response = activeClient.client.newCall(request).execute()
                            val body = response.body

                            if (response.isSuccessful && body != null) {
                                var ext = ""
                                val cdMatch = Regex("filename=\"?([^\";]+)\"?").find(contentDisposition ?: "")
                                if (cdMatch != null) ext = cdMatch.groupValues[1].substringAfterLast('.', "")
                                if (ext.isBlank()) ext = originalFileName.substringAfterLast('.', "")
                                ext = ext.lowercase().trim()
                                val safeExt = if (ext.isNotEmpty() && !ext.startsWith(".")) ".$ext" else ext

                                var finalName: String
                                if (cleanResult.contains("|||")) {
                                    val parts = cleanResult.split("|||")
                                    val courseCode = parts[0].replace(Regex("[^a-zA-Z0-9]"), "")
                                    val slNo = parts[1]

                                    if (slNo == "ALL") {
                                        finalName = "${courseCode}_All_Materials$safeExt"
                                    } else if (slNo == "GEN") {
                                        finalName = "${courseCode}_${originalFileName.replace(Regex("[\\\\/*?:\"<>|]"), "")}"
                                        if (!finalName.endsWith(safeExt, true)) finalName += safeExt
                                    } else {
                                        val dateRaw = parts[2]
                                        val topic = parts[3].replace(Regex("[^a-zA-Z0-9]"), "_").trim('_')
                                        val linkText = if (parts.size > 4) parts[4] else ""
                                        val typeSuffix = when {
                                            linkText.contains("Reference Material I", ignoreCase = true) && !linkText.contains("II") -> "Ref1"
                                            linkText.contains("Reference Material II", ignoreCase = true) && !linkText.contains("III") -> "Ref2"
                                            linkText.contains("Reference Material III", ignoreCase = true) -> "Ref3"
                                            linkText.contains("Reference Material IV", ignoreCase = true) -> "Ref4"
                                            linkText.contains("Reference", ignoreCase = true) -> "Ref"
                                            else -> "Main"
                                        }

                                        val formattedDate = try {
                                            val inFormat = SimpleDateFormat("dd-MM-yyyy", Locale.ENGLISH)
                                            val outFormat = SimpleDateFormat("dd-MMM-yy", Locale.ENGLISH)
                                            outFormat.format(inFormat.parse(dateRaw)!!)
                                        } catch (_: Exception) {
                                            dateRaw.replace("-", "")
                                        }

                                        val slPadded = slNo.padStart(2, '0')
                                        finalName = "${courseCode}_L${slPadded}_${formattedDate}_${topic}_$typeSuffix$safeExt"
                                    }
                                } else {
                                    finalName = "VTOP_${originalFileName.replace(Regex("[\\\\/*?:\"<>|]"), "")}"
                                    if (!finalName.endsWith(safeExt, true)) finalName += safeExt
                                }

                                val correctedMimeType = mimeType ?: "application/octet-stream"
                                val resolver = context.contentResolver
                                val values = ContentValues().apply {
                                    put(MediaStore.MediaColumns.DISPLAY_NAME, finalName)
                                    put(MediaStore.MediaColumns.MIME_TYPE, correctedMimeType)
                                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/VTOP_Materials")
                                }

                                val collection = if (Build.VERSION.SDK_INT >= 29) {
                                    MediaStore.Downloads.EXTERNAL_CONTENT_URI
                                } else {
                                    MediaStore.Files.getContentUri("external")
                                }
                                val uri: Uri = resolver.insert(collection, values)
                                    ?: throw Exception("Failed creating download entry")

                                val uniqueNotificationId = (upstreamUrl + System.currentTimeMillis()).hashCode()

                                resolver.openOutputStream(uri)?.use { outputStream ->
                                    val inputStream = body.byteStream()
                                    val buffer = ByteArray(8 * 1024)
                                    var bytesRead: Int
                                    var totalRead = 0L
                                    val contentLength = body.contentLength()
                                    var lastUpdate = System.currentTimeMillis()

                                    while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                                        outputStream.write(buffer, 0, bytesRead)
                                        totalRead += bytesRead

                                        val now = System.currentTimeMillis()
                                        if (now - lastUpdate > 100) {
                                            val progress = if (contentLength > 0) totalRead.toFloat() / contentLength else -1f
                                            val pct = if (progress >= 0) (progress * 100).toInt() else -1

                                            val formatSize = { bytes: Long ->
                                                if (bytes < 1024 * 1024) "${bytes / 1024} KB"
                                                else String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
                                            }
                                            val progressString = if (contentLength > 0) {
                                                "${formatSize(totalRead)} / ${formatSize(contentLength)}"
                                            } else {
                                                "${formatSize(totalRead)} downloaded"
                                            }

                                            PortalDownloadManager.updateDownload(downloadId, originalFileName, progress, progressString)

                                            NotificationHelper.showDownloadProgressNotification(
                                                context = context,
                                                notificationId = uniqueNotificationId,
                                                fileName = finalName,
                                                progress = pct,
                                                progressText = if (pct >= 0) "$progressString ($pct%)" else progressString
                                            )
                                            lastUpdate = now
                                        }
                                    }
                                }

                                isSuccess = true
                                withContext(Dispatchers.Main) {
                                    PortalDownloadManager.updateDownload(
                                        downloadId, finalName, 1f, "Download Complete", uri, correctedMimeType
                                    )
                                    NotificationHelper.dismissNotification(context, uniqueNotificationId)
                                    NotificationHelper.showDownloadNotificationFromUri(
                                        context, uri, finalName, correctedMimeType,
                                        "Download Complete", "Tap to open $finalName"
                                    )
                                }
                            } else {
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(context, "Download rejected by server", Toast.LENGTH_SHORT).show()
                                }
                            }
                        } catch (_: Exception) {
                            withContext(Dispatchers.Main) {
                                Toast.makeText(context, "Download Failed", Toast.LENGTH_SHORT).show()
                            }
                        } finally {
                            withContext(Dispatchers.Main) {
                                if (!isSuccess) PortalDownloadManager.removeDownload(downloadId)
                            }
                        }
                    }
                }
            }

            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                    Log.d(TAG, "WebView started loading: $url")
                    onPageLoading(true)
                    PortalController.updateCurrentUrl(url?.replace(proxy.baseUrl, VTOP_BASE))
                    if (isAllowedUrl(url)) {
                        view.evaluateJavascript(ACTIVITY_MONITOR_JS, null)
                        view.evaluateJavascript(buildPreferencesJs(currentDarkTheme, currentDesktopMode), null)
                    }
                }

                override fun onPageCommitVisible(view: WebView, url: String?) {
                    if (isAllowedUrl(url)) {
                        view.evaluateJavascript(ACTIVITY_MONITOR_JS, null)
                        view.evaluateJavascript(buildPreferencesJs(currentDarkTheme, currentDesktopMode), null)
                    }
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    Log.d(TAG, "WebView finished loading: $url")
                    onPageLoading(false)
                    if (!isAllowedUrl(url)) return

                    view.evaluateJavascript(ACTIVITY_MONITOR_JS, null)
                    view.evaluateJavascript(buildPreferencesJs(currentDarkTheme, currentDesktopMode), null)

                    val path = Uri.parse(url).path.orEmpty()
                    if (path.startsWith("/vtop/login")) {
                        Log.i(TAG, "Landed on login page: $path")
                        onSessionExpired()
                        return
                    }

                    view.evaluateJavascript(
                        """
                        (function() {
                            if ($AUTHENTICATED_CHECK_JS) return 'ALIVE';
                            return 'OTHER';
                        })();
                        """.trimIndent()
                    ) { rawResult ->
                        if (rawResult?.trim('"') == "ALIVE") {
                            onTitleUpdate(view.title?.takeIf { it.isNotBlank() }?.take(30) ?: "VTOP Dashboard")
                        }
                    }
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) {
                        Log.w(TAG, "Main-frame error ${error.errorCode} on ${request.url.path}")
                        onPageLoading(false)
                    }
                }

                override fun onReceivedHttpError(
                    view: WebView,
                    request: WebResourceRequest,
                    errorResponse: WebResourceResponse
                ) {
                    if (request.isForMainFrame) {
                        Log.w(TAG, "Main-frame HTTP ${errorResponse.statusCode} on ${request.url.path}")
                    }
                }

                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                    Log.e(TAG, "Chromium Render Process crashed! Rebooting session...")
                    onSessionExpired()
                    return true
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    return !isAllowedUrl(request.url.toString())
                }
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    webView.onResume()
                    webView.resumeTimers()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    webView.onPause()
                    webView.pauseTimers()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        PortalController.commands.collect { command ->
            when (command) {
                is PortalCommand.Reload -> webView.reload()
                is PortalCommand.GoBack -> if (webView.canGoBack()) webView.goBack()
                is PortalCommand.LoadUrl -> webView.loadUrl(command.url.replace(VTOP_BASE, proxy.baseUrl))
                is PortalCommand.ExecuteJs -> webView.evaluateJavascript(command.script, null)
            }
        }
    }

    LaunchedEffect(vtopThemeDark, desktopMode) {
        webView.evaluateJavascript(buildPreferencesJs(vtopThemeDark, desktopMode), null)
    }

    LaunchedEffect(proxy) {
        webView.loadUrl("${proxy.baseUrl}/vtop/content")
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { webView },
            modifier = Modifier.fillMaxSize()
        )

        if (downloads.isNotEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    downloads.forEach { (id, data) ->
                        val (name, prog, progText, uri, mime) = data

                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = {
                                if (it == SwipeToDismissBoxValue.EndToStart || it == SwipeToDismissBoxValue.StartToEnd) {
                                    PortalDownloadManager.removeDownload(id)
                                    true
                                } else {
                                    false
                                }
                            }
                        )

                        SwipeToDismissBox(
                            state = dismissState,
                            backgroundContent = {
                                val color by animateColorAsState(
                                    targetValue = when (dismissState.targetValue) {
                                        SwipeToDismissBoxValue.Settled -> Color.Transparent
                                        else -> MaterialTheme.colorScheme.errorContainer
                                    },
                                    label = "dismissColor"
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(color, RoundedCornerShape(12.dp))
                                        .padding(horizontal = 20.dp),
                                    contentAlignment = if (dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd) {
                                        Alignment.CenterStart
                                    } else {
                                        Alignment.CenterEnd
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Dismiss",
                                        tint = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            },
                            content = {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = premiumSurfaceColor()),
                                    border = BorderStroke(1.dp, premiumBorderColor()),
                                    shape = RoundedCornerShape(12.dp),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = name,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                                            )
                                            if (prog in 0f..<1f) {
                                                Text(
                                                    text = "${(prog * 100).toInt()}%",
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        if (progText.isNotEmpty()) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = progText,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(10.dp))

                                        if (prog < 1f) {
                                            if (prog < 0f) {
                                                LinearProgressIndicator(
                                                    modifier = Modifier.fillMaxWidth().height(4.dp),
                                                    color = MaterialTheme.colorScheme.primary,
                                                    strokeCap = StrokeCap.Round
                                                )
                                            } else {
                                                LinearProgressIndicator(
                                                    progress = { prog },
                                                    modifier = Modifier.fillMaxWidth().height(4.dp),
                                                    color = MaterialTheme.colorScheme.primary,
                                                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f),
                                                    strokeCap = StrokeCap.Round
                                                )
                                            }
                                        } else {
                                            Row(
                                                horizontalArrangement = Arrangement.End,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                if (mime == "application/pdf" && uri != null) {
                                                    TextButton(onClick = { pdfUriToView = uri }) { Text("View PDF") }
                                                }
                                                TextButton(onClick = { PortalDownloadManager.removeDownload(id) }) {
                                                    Text("Dismiss", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    pdfUriToView?.let { uri ->
        NativePdfViewer(pdfUri = uri, onDismiss = { pdfUriToView = null })
    }

    DisposableEffect(Unit) {
        onDispose {
            Log.i(TAG, "Destroying WebView to free RAM")
            CookieManager.getInstance().flush()
            webView.stopLoading()
            webView.clearHistory()
            webView.removeAllViews()
            webView.destroy()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NativePdfViewer(pdfUri: Uri, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var pdfRenderer by remember { mutableStateOf<PdfRenderer?>(null) }
    var fileDescriptor by remember { mutableStateOf<ParcelFileDescriptor?>(null) }
    val density = LocalDensity.current.density

    DisposableEffect(pdfUri) {
        try {
            fileDescriptor = context.contentResolver.openFileDescriptor(pdfUri, "r")
            if (fileDescriptor != null) {
                pdfRenderer = PdfRenderer(fileDescriptor!!)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        onDispose {
            pdfRenderer?.close()
            fileDescriptor?.close()
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopAppBar(
                    title = { Text("PDF Viewer", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = premiumSurfaceColor())
                )
                if (pdfRenderer == null) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                } else {
                    val pageCount = pdfRenderer!!.pageCount
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().background(Color(0xFF222222)),
                        contentPadding = PaddingValues(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(pageCount) { index ->
                            PdfPage(pdfRenderer!!, index, density)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPage(pdfRenderer: PdfRenderer, pageIndex: Int, density: Float) {
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(pageIndex) {
        withContext(Dispatchers.IO) {
            val page = pdfRenderer.openPage(pageIndex)
            val width = (page.width * density).toInt()
            val height = (page.height * density).toInt()

            val renderedBitmap = createBitmap(width, height)
            renderedBitmap.eraseColor(android.graphics.Color.WHITE)

            page.render(renderedBitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            page.close()

            bitmap = renderedBitmap
        }
    }

    DisposableEffect(bitmap) {
        val current = bitmap
        onDispose {
            current?.recycle()
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = "PDF Page ${pageIndex + 1}",
            modifier = Modifier.fillMaxWidth(),
            contentScale = ContentScale.FillWidth
        )
    } else {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(0.75f).background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
    }
}