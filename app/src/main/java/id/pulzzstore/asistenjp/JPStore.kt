package id.pulzzstore.asistenjp

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

object JPStore {
    private const val PREF_NAME = "asisten_jp_v2_store"
    private const val KEY_CONFIG = "config_json"
    private const val KEY_PRODUCTS = "products_json"
    private const val KEY_ADMINS = "admins_json"
    private const val KEY_FORMATS = "formats_json"
    private const val KEY_LOGS = "logs_json"
    private const val MAX_LOGS = 200
    private const val MAX_FORMATS = 100

    @Volatile
    var sessionActive: Boolean = false

    @Volatile
    var sessionStartMs: Long = 0L

    @Volatile
    var breakUntilMs: Long = 0L

    @Volatile
    var lastCycleAtMs: Long = 0L

    @Volatile
    var lastDetectedTitle: String = ""

    @Volatile
    var lastDetectedText: String = ""

    @Volatile
    var lastMatchedName: String = ""

    @Volatile
    var lastMatchedScore: Int = 0

    @Volatile
    var overlayVisible: Boolean = false

    private fun prefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    }

    @Synchronized
    fun ensureDefaults(context: Context) {
        val p = prefs(context)
        if (!p.contains(KEY_CONFIG)) {
            p.edit().putString(KEY_CONFIG, defaultConfig().toString()).apply()
        }
        if (!p.contains(KEY_PRODUCTS)) {
            p.edit().putString(KEY_PRODUCTS, defaultProducts().toString()).apply()
        }
        if (!p.contains(KEY_ADMINS)) {
            p.edit().putString(KEY_ADMINS, defaultAdmins().toString()).apply()
        }
        if (!p.contains(KEY_FORMATS)) {
            p.edit().putString(KEY_FORMATS, JSONArray().toString()).apply()
        }
        if (!p.contains(KEY_LOGS)) {
            p.edit().putString(KEY_LOGS, JSONArray().toString()).apply()
        }
    }

    private fun defaultConfig(): JSONObject {
        return JSONObject()
            .put("cycleIntervalSec", 10)
            .put("adminCooldownSec", 10)
            .put("workMinutesBeforeBreak", 10)
            .put("breakMinutes", 3)
            .put("minMatchScore", 2)
            .put("mode", "tanya_dulu")
            .put("autoRecordFormat", true)
            .put("targetPackage", "com.whatsapp")
            .put("askTemplate", "Halo admin, {produk} ready ya? Boleh cek format terbaru / info prosesnya?")
    }

    private fun defaultProducts(): JSONArray {
        return JSONArray()
            .put(
                JSONObject()
                    .put("id", "prod-ig-foll")
                    .put("name", "Instagram Followers")
                    .put("category", "Instagram")
                    .put("keywords", JSONArray(listOf("ig followers", "followers ig", "follower instagram", "suntik ig", "foll ig")))
                    .put("excludeKeywords", JSONArray(listOf("apk premium", "akun ff", "netflix", "canva pro")))
                    .put("replyTemplate", "Ready Instagram Followers (garansi/non-garansi) harga reseller PULZZ STORE.")
                    .put("enabled", true)
            )
            .put(
                JSONObject()
                    .put("id", "prod-ig-like")
                    .put("name", "Instagram Likes & Views")
                    .put("category", "Instagram")
                    .put("keywords", JSONArray(listOf("likes ig", "like ig", "views ig", "view reels", "reels ig")))
                    .put("excludeKeywords", JSONArray(listOf("apk premium", "akun ff")))
                    .put("replyTemplate", "Ready Likes & Views Reels Instagram proses cepat.")
                    .put("enabled", true)
            )
            .put(
                JSONObject()
                    .put("id", "prod-tt-foll")
                    .put("name", "TikTok Followers & FYP Boost")
                    .put("category", "TikTok")
                    .put("keywords", JSONArray(listOf("tiktok followers", "followers tiktok", "foll tt", "views tiktok", "likes tiktok", "view tt")))
                    .put("excludeKeywords", JSONArray(listOf("apk premium", "akun ff")))
                    .put("replyTemplate", "Ready TikTok Followers, Likes & Views harga reseller.")
                    .put("enabled", true)
            )
            .put(
                JSONObject()
                    .put("id", "prod-wa-ch")
                    .put("name", "WhatsApp Channel Followers & React")
                    .put("category", "WhatsApp")
                    .put("keywords", JSONArray(listOf("saluran wa", "channel wa", "wa channel", "follower saluran", "react saluran", "reaction wa")))
                    .put("excludeKeywords", JSONArray(listOf("apk premium", "akun ff")))
                    .put("replyTemplate", "Ready Followers & Reaction Saluran WhatsApp.")
                    .put("enabled", true)
            )
    }

    private fun defaultAdmins(): JSONArray {
        return JSONArray()
            .put(
                JSONObject()
                    .put("id", "adm-1")
                    .put("label", "Admin JP Utama")
                    .put("phoneOrName", "Admin JP")
                    .put("uniqueFormatNote", "Format standar list jaspost")
                    .put("active", true)
                    .put("lastForwardedAt", 0L)
                    .put("totalSent", 0)
            )
    }

    fun getConfig(context: Context): JSONObject {
        ensureDefaults(context)
        return try {
            JSONObject(prefs(context).getString(KEY_CONFIG, defaultConfig().toString()) ?: "{}")
        } catch (_: Exception) {
            defaultConfig()
        }
    }

    fun saveConfig(context: Context, json: String): Boolean {
        return try {
            val obj = JSONObject(json)
            prefs(context).edit().putString(KEY_CONFIG, obj.toString()).apply()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getProducts(context: Context): JSONArray {
        ensureDefaults(context)
        return try {
            JSONArray(prefs(context).getString(KEY_PRODUCTS, "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
    }

    fun saveProducts(context: Context, json: String): Boolean {
        return try {
            val arr = JSONArray(json)
            prefs(context).edit().putString(KEY_PRODUCTS, arr.toString()).apply()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getAdmins(context: Context): JSONArray {
        ensureDefaults(context)
        return try {
            JSONArray(prefs(context).getString(KEY_ADMINS, "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
    }

    fun saveAdmins(context: Context, json: String): Boolean {
        return try {
            val arr = JSONArray(json)
            prefs(context).edit().putString(KEY_ADMINS, arr.toString()).apply()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getRecordedFormats(context: Context): JSONArray {
        ensureDefaults(context)
        return try {
            JSONArray(prefs(context).getString(KEY_FORMATS, "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
    }

    fun saveRecordedFormats(context: Context, json: String): Boolean {
        return try {
            val arr = JSONArray(json)
            prefs(context).edit().putString(KEY_FORMATS, arr.toString()).apply()
            true
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    fun recordUniqueFormat(context: Context, adminLabel: String, rawText: String): Boolean {
        if (ProductMatcher.looksLikeBuyerMessage(rawText)) return false
        val fp = ProductMatcher.formatFingerprint(rawText)
        if (fp.length < 8) return false

        val arr = getRecordedFormats(context)
        val now = nowStamp()

        for (i in 0 until arr.length()) {
            val existing = arr.optJSONObject(i) ?: continue
            if (existing.optString("fingerprint") == fp) {
                existing.put("count", existing.optInt("count", 1) + 1)
                existing.put("lastSeenAt", now)
                prefs(context).edit().putString(KEY_FORMATS, arr.toString()).apply()
                return false
            }
        }

        val entry = JSONObject()
            .put("id", "fmt-" + UUID.randomUUID().toString().take(8))
            .put("fingerprint", fp)
            .put("adminLabel", adminLabel.ifBlank { "Tidak dikenal" })
            .put("sampleText", rawText.take(280))
            .put("detectedKeywords", ProductMatcher.extractKeywords(rawText))
            .put("count", 1)
            .put("firstSeenAt", now)
            .put("lastSeenAt", now)

        val updated = JSONArray()
        updated.put(entry)
        val limit = minOf(arr.length(), MAX_FORMATS - 1)
        for (i in 0 until limit) {
            arr.optJSONObject(i)?.let { updated.put(it) }
        }
        prefs(context).edit().putString(KEY_FORMATS, updated.toString()).apply()
        addLog(context, "FORMAT", "Format admin baru terekam", "${entry.optString("adminLabel")}: ${rawText.take(60)}", 0)
        return true
    }

    fun getLogs(context: Context): JSONArray {
        ensureDefaults(context)
        return try {
            JSONArray(prefs(context).getString(KEY_LOGS, "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
    }

    @Synchronized
    fun addLog(context: Context, type: String, title: String, detail: String, score: Int = 0) {
        val current = getLogs(context)
        val item = JSONObject()
            .put("timestamp", nowStamp())
            .put("type", type)
            .put("title", title)
            .put("detail", detail.take(240))
            .put("score", score)

        val updated = JSONArray()
        updated.put(item)
        val limit = minOf(current.length(), MAX_LOGS - 1)
        for (i in 0 until limit) {
            current.optJSONObject(i)?.let { updated.put(it) }
        }
        prefs(context).edit().putString(KEY_LOGS, updated.toString()).apply()
    }

    fun clearLogs(context: Context) {
        prefs(context).edit().putString(KEY_LOGS, JSONArray().toString()).apply()
    }

    @Synchronized
    fun pickNextEligibleAdmin(context: Context): JSONObject? {
        val admins = getAdmins(context)
        val cooldownMs = getConfig(context).optInt("adminCooldownSec", 10).coerceAtLeast(3) * 1000L
        val now = System.currentTimeMillis()
        var best: JSONObject? = null
        var oldestForward = Long.MAX_VALUE

        for (i in 0 until admins.length()) {
            val adm = admins.optJSONObject(i) ?: continue
            if (!adm.optBoolean("active", true)) continue
            val last = adm.optLong("lastForwardedAt", 0L)
            if (now - last >= cooldownMs && last < oldestForward) {
                oldestForward = last
                best = adm
            }
        }
        return best
    }

    @Synchronized
    fun markAdminForwarded(context: Context, adminId: String) {
        val admins = getAdmins(context)
        val now = System.currentTimeMillis()
        for (i in 0 until admins.length()) {
            val adm = admins.optJSONObject(i) ?: continue
            if (adm.optString("id") == adminId) {
                adm.put("lastForwardedAt", now)
                adm.put("totalSent", adm.optInt("totalSent", 0) + 1)
                break
            }
        }
        prefs(context).edit().putString(KEY_ADMINS, admins.toString()).apply()
    }

    @Synchronized
    fun resetAllCooldowns(context: Context) {
        val admins = getAdmins(context)
        for (i in 0 until admins.length()) {
            admins.optJSONObject(i)?.put("lastForwardedAt", 0L)
        }
        prefs(context).edit().putString(KEY_ADMINS, admins.toString()).apply()
        addLog(context, "INFO", "Cooldown direset", "Semua antrean admin siap dipakai kembali.", 0)
    }

    fun exportBundle(context: Context): String {
        val bundle = JSONObject()
            .put("app", "Asisten JP")
            .put("version", "2.0.0")
            .put("exportedAt", nowStamp())
            .put("config", getConfig(context))
            .put("products", getProducts(context))
            .put("admins", getAdmins(context))
            .put("recordedFormats", getRecordedFormats(context))
            .put("logs", getLogs(context))
        return bundle.toString(2)
    }

    @Synchronized
    fun importBundle(context: Context, json: String): Boolean {
        return try {
            val obj = JSONObject(json)
            val editor = prefs(context).edit()
            obj.optJSONObject("config")?.let { editor.putString(KEY_CONFIG, it.toString()) }
            obj.optJSONArray("products")?.let { editor.putString(KEY_PRODUCTS, it.toString()) }
            obj.optJSONArray("admins")?.let { editor.putString(KEY_ADMINS, it.toString()) }
            obj.optJSONArray("recordedFormats")?.let { editor.putString(KEY_FORMATS, it.toString()) }
            editor.apply()
            addLog(context, "INFO", "Import JSON berhasil", "Konfigurasi lokal diperbarui.", 0)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun checkAndAdvanceSessionBreak(context: Context): Boolean {
        if (!sessionActive) return false
        val now = System.currentTimeMillis()
        if (breakUntilMs > now) {
            return true
        }
        if (breakUntilMs > 0L && now >= breakUntilMs) {
            breakUntilMs = 0L
            sessionStartMs = now
            addLog(context, "INFO", "Istirahat selesai", "Sesi pengecekan dilanjutkan.", 0)
            return false
        }

        val cfg = getConfig(context)
        val workMs = cfg.optInt("workMinutesBeforeBreak", 10).coerceAtLeast(1) * 60_000L
        val breakMs = cfg.optInt("breakMinutes", 3).coerceAtLeast(1) * 60_000L

        if (sessionStartMs == 0L) {
            sessionStartMs = now
        } else if (now - sessionStartMs >= workMs) {
            breakUntilMs = now + breakMs
            addLog(context, "REHAT", "Istirahat otomatis dimulai", "Jeda aman ${cfg.optInt("breakMinutes", 3)} menit.", 0)
            return true
        }
        return false
    }

    fun remainingBreakSec(): Int {
        val diff = breakUntilMs - System.currentTimeMillis()
        return if (diff > 0L) (diff / 1000L).toInt() else 0
    }

    fun remainingWorkSec(context: Context): Int {
        if (!sessionActive || sessionStartMs == 0L) return 0
        val workMs = getConfig(context).optInt("workMinutesBeforeBreak", 10).coerceAtLeast(1) * 60_000L
        val diff = workMs - (System.currentTimeMillis() - sessionStartMs)
        return if (diff > 0L) (diff / 1000L).toInt() else 0
    }

    fun remainingCycleSec(context: Context): Int {
        val cycleMs = getConfig(context).optInt("cycleIntervalSec", 10).coerceAtLeast(3) * 1000L
        val diff = cycleMs - (System.currentTimeMillis() - lastCycleAtMs)
        return if (diff > 0L) (diff / 1000L).toInt() else 0
    }

    fun buildStateJson(context: Context): String {
        val root = JSONObject()
            .put("config", getConfig(context))
            .put("products", getProducts(context))
            .put("admins", getAdmins(context))
            .put("recordedFormats", getRecordedFormats(context))
            .put("logs", getLogs(context))
            .put("runtime", JSONObject()
                .put("sessionActive", sessionActive)
                .put("overlayVisible", overlayVisible)
                .put("isBreak", breakUntilMs > System.currentTimeMillis())
                .put("remainingBreakSec", remainingBreakSec())
                .put("remainingWorkSec", remainingWorkSec(context))
                .put("remainingCycleSec", remainingCycleSec(context))
                .put("lastDetectedTitle", lastDetectedTitle)
                .put("lastDetectedText", lastDetectedText.take(180))
                .put("lastMatchedName", lastMatchedName)
                .put("lastMatchedScore", lastMatchedScore)
                .put("nowMs", System.currentTimeMillis())
            )
        return root.toString()
    }

    private fun nowStamp(): String {
        return SimpleDateFormat("dd/MM HH:mm:ss", Locale.ROOT).format(Date())
    }
}
