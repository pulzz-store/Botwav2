package id.pulzzstore.asistenjp

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(JPStore.exportBundle(this).toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this, "JSON berhasil diekspor.", Toast.LENGTH_SHORT).show()
                refreshWebUi()
            } catch (e: Exception) {
                Toast.makeText(this, "Gagal ekspor: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val text = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                if (!text.isNullOrBlank() && JPStore.importBundle(this, text)) {
                    Toast.makeText(this, "Data JSON berhasil diimpor.", Toast.LENGTH_SHORT).show()
                    refreshWebUi()
                } else {
                    Toast.makeText(this, "Format JSON tidak valid.", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this, "Gagal impor: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        refreshWebUi()
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        JPStore.ensureDefaults(this)

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            addJavascriptInterface(AndroidBridge(this@MainActivity), "AndroidBridge")
        }
        setContentView(webView)
        webView.loadUrl("file:///android_asset/index.html")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finish()
                }
            }
        })

        requestNotifIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        refreshWebUi()
    }

    private fun refreshWebUi() {
        if (::webView.isInitialized) {
            webView.post {
                webView.evaluateJavascript("if (window.onNativeRefresh) window.onNativeRefresh();", null)
            }
        }
    }

    private fun requestNotifIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun isAccessibilityEnabled(): Boolean {
        val serviceName = "$packageName/${AsistenJPAccessibilityService::class.java.canonicalName}"
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(":").any {
            it.equals(serviceName, ignoreCase = true) ||
                it.equals("$packageName/.AsistenJPAccessibilityService", ignoreCase = true)
        }
    }

    private fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    inner class AndroidBridge(private val activity: MainActivity) {

        @JavascriptInterface
        fun getStateJson(): String = JPStore.buildStateJson(activity)

        @JavascriptInterface
        fun getStatusJson(): String {
            return JSONObject()
                .put("accessibilityEnabled", activity.isAccessibilityEnabled())
                .put("accessibilityConnected", AsistenJPAccessibilityService.isRunning())
                .put("overlayPermission", Settings.canDrawOverlays(activity))
                .put("batteryOptimizedFree", activity.isIgnoringBatteryOptimizations())
                .put("overlayVisible", JPStore.overlayVisible)
                .put("sessionActive", JPStore.sessionActive)
                .toString()
        }

        @JavascriptInterface
        fun saveConfigJson(json: String): Boolean = JPStore.saveConfig(activity, json)

        @JavascriptInterface
        fun saveProductsJson(json: String): Boolean = JPStore.saveProducts(activity, json)

        @JavascriptInterface
        fun saveAdminsJson(json: String): Boolean = JPStore.saveAdmins(activity, json)

        @JavascriptInterface
        fun saveRecordedFormatsJson(json: String): Boolean = JPStore.saveRecordedFormats(activity, json)

        @JavascriptInterface
        fun clearLogs() {
            JPStore.clearLogs(activity)
        }

        @JavascriptInterface
        fun resetCooldowns() {
            JPStore.resetAllCooldowns(activity)
        }

        @JavascriptInterface
        fun testMatchJson(text: String): String {
            val cfg = JPStore.getConfig(activity)
            val minScore = cfg.optInt("minMatchScore", 2)
            val res = ProductMatcher.match(text, JPStore.getProducts(activity), minScore)
            val buyer = ProductMatcher.looksLikeBuyerMessage(text)
            return JSONObject()
                .put("isBuyerLike", buyer)
                .put("matched", res != null)
                .put("productName", res?.productName ?: "")
                .put("score", res?.score ?: 0)
                .put("keywords", res?.matchedKeywords?.joinToString(", ") ?: "")
                .toString()
        }

        @JavascriptInterface
        fun startOverlayAndSession() {
            activity.runOnUiThread {
                if (!Settings.canDrawOverlays(activity)) {
                    openOverlaySettings()
                    return@runOnUiThread
                }
                JPStore.sessionActive = true
                JPStore.sessionStartMs = System.currentTimeMillis()
                JPStore.breakUntilMs = 0L
                FloatingOverlayService.start(activity)
                val cycleSec = JPStore.getConfig(activity).optInt("cycleIntervalSec", 10)
                JPStore.addLog(activity, "START", "Sesi & Overlay aktif", "Siklus $cycleSec dtk.")
                activity.refreshWebUi()
            }
        }

        @JavascriptInterface
        fun stopOverlayAndSession() {
            activity.runOnUiThread {
                JPStore.sessionActive = false
                JPStore.breakUntilMs = 0L
                AsistenJPAccessibilityService.instance?.triggerStop()
                FloatingOverlayService.stop(activity)
                activity.refreshWebUi()
            }
        }

        @JavascriptInterface
        fun openAccessibilitySettings() {
            activity.runOnUiThread {
                activity.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        @JavascriptInterface
        fun openOverlaySettings() {
            activity.runOnUiThread {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${activity.packageName}")
                )
                activity.startActivity(intent)
            }
        }

        @JavascriptInterface
        fun openBatterySettings() {
            activity.runOnUiThread {
                try {
                    val intent = Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:${activity.packageName}")
                    )
                    activity.startActivity(intent)
                } catch (_: Exception) {
                    activity.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
        }

        @JavascriptInterface
        fun openWhatsApp() {
            activity.runOnUiThread {
                val target = JPStore.getConfig(activity).optString("targetPackage", "com.whatsapp")
                val pkg = if (target == "com.whatsapp.w4b") "com.whatsapp.w4b" else "com.whatsapp"
                val launch = activity.packageManager.getLaunchIntentForPackage(pkg)
                    ?: activity.packageManager.getLaunchIntentForPackage("com.whatsapp")
                    ?: activity.packageManager.getLaunchIntentForPackage("com.whatsapp.w4b")
                if (launch != null) {
                    activity.startActivity(launch)
                } else {
                    Toast.makeText(activity, "WhatsApp tidak ditemukan di HP ini.", Toast.LENGTH_SHORT).show()
                }
            }
        }

        @JavascriptInterface
        fun triggerExportFile() {
            activity.runOnUiThread {
                activity.exportLauncher.launch("asisten-jp-v2-backup.json")
            }
        }

        @JavascriptInterface
        fun triggerImportFile() {
            activity.runOnUiThread {
                activity.importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            }
        }

        @JavascriptInterface
        fun exportJsonText(): String = JPStore.exportBundle(activity)

        @JavascriptInterface
        fun importJsonText(json: String): Boolean {
            val ok = JPStore.importBundle(activity, json)
            activity.refreshWebUi()
            return ok
        }

        @JavascriptInterface
        fun copyToClipboard(text: String) {
            activity.runOnUiThread {
                val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("AsistenJP", text))
                Toast.makeText(activity, "Disalin ke clipboard.", Toast.LENGTH_SHORT).show()
            }
        }

        @JavascriptInterface
        fun showToast(msg: String) {
            activity.runOnUiThread {
                Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }
}
