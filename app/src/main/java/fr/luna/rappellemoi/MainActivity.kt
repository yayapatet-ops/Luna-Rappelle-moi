package fr.luna.rappellemoi

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.OutputStreamWriter

class MainActivity : ComponentActivity() {
    private lateinit var webView: WebView
    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null
    private var exportPayload: String = ""

    private val openJson = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            fileChooserCallback?.onReceiveValue(null)
        } else {
            fileChooserCallback?.onReceiveValue(arrayOf(uri))
        }
        fileChooserCallback = null
    }

    private val saveJson = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            try {
                contentResolver.openOutputStream(uri)?.use { out ->
                    OutputStreamWriter(out, Charsets.UTF_8).use { it.write(exportPayload) }
                }
                Toast.makeText(this, "Sauvegarde exportée", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                Toast.makeText(this, "Impossible d'exporter la sauvegarde", Toast.LENGTH_LONG).show()
            }
        }
        exportPayload = ""
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        webView = WebView(this)
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.allowFileAccess = true
        webView.settings.allowContentAccess = true
        webView.webViewClient = WebViewClient()
        webView.addJavascriptInterface(AndroidBridge(), "AndroidBridge")
        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                params: FileChooserParams?
            ): Boolean {
                fileChooserCallback?.onReceiveValue(null)
                fileChooserCallback = callback
                openJson.launch(arrayOf("application/json", "text/json", "*/*"))
                return true
            }
        }
        setContentView(webView)
        webView.loadUrl("file:///android_asset/index.html")
    }

    private inner class AndroidBridge {
        @JavascriptInterface
        fun exportJson(json: String) {
            runOnUiThread {
                exportPayload = json
                saveJson.launch("rappelle-moi-sauvegarde.json")
            }
        }

        @JavascriptInterface
        fun openSearch(query: String) {
            val safeQuery = query.take(500)
            runOnUiThread {
                try {
                    val searchUri = Uri.parse("https://www.google.com/search?q=" + Uri.encode(safeQuery))
                    startActivity(Intent(Intent.ACTION_VIEW, searchUri))
                } catch (_: Exception) {
                    Toast.makeText(this@MainActivity, "Aucun navigateur disponible", Toast.LENGTH_LONG).show()
                }
            }
        }

        @JavascriptInterface
        fun showMessage(message: String) {
            runOnUiThread { Toast.makeText(this@MainActivity, message, Toast.LENGTH_SHORT).show() }
        }
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }
}
