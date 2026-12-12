package kg.coffeebloom.app

import kg.coffeebloom.app.ui.*

import android.net.Uri
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

class PilotLinksActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val hostId = resources.getIdentifier("bloom_links_host", "string", packageName)
        val host = if (hostId == 0) null else getString(hostId)
        val uri = intent.data
        if (host == null || uri == null || !matchesOrigin(uri, host) || uri.path !in setOf("/group", "/gift")) {
            finish()
            return
        }
        setContent {
            MaterialTheme(colorScheme = bloomColors) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                        SheetHeader(if (uri.path == "/group") "Общий заказ" else "Подарок", ::finish)
                        AndroidView(
                            factory = { context ->
                                WebView(context).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false
                                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                            return !matchesOrigin(request.url, host)
                                        }
                                    }
                                    loadUrl(uri.toString())
                                }
                            },
                            modifier = Modifier.weight(1f),
                            onReset = null,
                            onRelease = { it.destroy() }
                        )
                    }
                }
            }
        }
    }

    private fun matchesOrigin(uri: Uri, host: String) = uri.scheme == "https" &&
        uri.host.equals(host, ignoreCase = true) && uri.userInfo == null && (uri.port == -1 || uri.port == 443)
}
