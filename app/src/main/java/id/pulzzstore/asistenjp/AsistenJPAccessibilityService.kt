package id.pulzzstore.asistenjp

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

class AsistenJPAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastProcessedSignature: String = ""
    private var lastActionStepAt: Long = 0L

    companion object {
        @Volatile
        var instance: AsistenJPAccessibilityService? = null
            private set

        fun isRunning(): Boolean = instance != null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        JPStore.addLog(this, "INFO", "Accessibility aktif", "Siap memantau layar WhatsApp lokal.")
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onInterrupt() {
        handler.removeCallbacksAndMessages(null)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") return

        val cfg = JPStore.getConfig(this)
        val targetPkg = cfg.optString("targetPackage", "com.whatsapp")
        if (targetPkg != "both" && targetPkg != pkg) return

        val root = rootInActiveWindow ?: return
        val title = readChatTitle(root)
        val messages = readVisibleMessages(root)
        if (messages.isEmpty()) return

        val latestText = messages.last()
        JPStore.lastDetectedTitle = title
        JPStore.lastDetectedText = latestText

        val sig = "$title::${latestText.take(120)}"
        val now = System.currentTimeMillis()
        val cycleMs = cfg.optInt("cycleIntervalSec", 10).coerceAtLeast(3) * 1000L

        // Fast cycle guard: keep checks safe within the configured 10-second cycle
        if (sig == lastProcessedSignature && now - JPStore.lastCycleAtMs < cycleMs) {
            return
        }

        // Auto-record unique admin message formats (skips buyer-like inquiries)
        if (cfg.optBoolean("autoRecordFormat", true)) {
            JPStore.recordUniqueFormat(this, title, latestText)
        }

        val minScore = cfg.optInt("minMatchScore", 2)
        val matched = ProductMatcher.match(latestText, JPStore.getProducts(this), minScore)
        if (matched != null) {
            JPStore.lastMatchedName = matched.productName
            JPStore.lastMatchedScore = matched.score
        } else {
            JPStore.lastMatchedName = ""
            JPStore.lastMatchedScore = 0
        }

        if (!JPStore.sessionActive) return
        if (JPStore.checkAndAdvanceSessionBreak(this)) return

        if (now - JPStore.lastCycleAtMs < cycleMs) return
        JPStore.lastCycleAtMs = now
        lastProcessedSignature = sig

        if (matched != null) {
            val mode = cfg.optString("mode", "tanya_dulu")
            JPStore.addLog(
                this,
                "MATCH",
                "Cocok: ${matched.productName}",
                "Skor ${matched.score} [${matched.matchedKeywords.joinToString(", ")}] — mode $mode",
                matched.score
            )
            when (mode) {
                "otomatis" -> executeForwardJP(autoTriggered = true)
                "tanya_dulu" -> showToast("Cocok: ${matched.productName} (skor ${matched.score}). Tekan JP/Tanya.")
            }
        }
    }

    fun triggerStop() {
        handler.removeCallbacksAndMessages(null)
        JPStore.sessionActive = false
        JPStore.breakUntilMs = 0L
        JPStore.addLog(this, "STOP", "Otomasi dihentikan", "Semua antrean & callback dibatalkan.")
        showToast("Asisten JP dihentikan.")
    }

    fun triggerAskTemplate() {
        val root = rootInActiveWindow
        if (root == null) {
            showToast("Buka chat WhatsApp terlebih dahulu.")
            return
        }
        val cfg = JPStore.getConfig(this)
        val productLabel = JPStore.lastMatchedName.ifBlank { "layanan jasun" }
        val text = cfg.optString(
            "askTemplate",
            "Halo admin, {produk} ready ya?"
        ).replace("{produk}", productLabel)

        val inputNode = findEditableNode(root)
        if (inputNode == null) {
            showToast("Kolom pesan WA tidak ditemukan di layar ini.")
            JPStore.addLog(this, "WARN", "Tanya gagal", "Kolom input pesan tidak terdeteksi.")
            return
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (ok) {
            JPStore.addLog(this, "TANYA", "Draft Tanya dimasukkan", text)
            if (cfg.optString("mode", "tanya_dulu") == "otomatis") {
                handler.postDelayed({ clickSendButton() }, 450L)
            } else {
                showToast("Draft pesan siap — cek lalu tekan Kirim.")
            }
        } else {
            showToast("Gagal mengisi teks otomatis.")
        }
    }

    fun executeForwardJP(autoTriggered: Boolean = false) {
        if (JPStore.checkAndAdvanceSessionBreak(this)) {
            showToast("Sedang istirahat otomatis (${JPStore.remainingBreakSec()} dtk).")
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastActionStepAt < 1200L) return
        lastActionStepAt = now

        val admin = JPStore.pickNextEligibleAdmin(this)
        if (admin == null) {
            val msg = "Semua admin aktif masih cooldown / kosong."
            JPStore.addLog(this, "COOLDOWN", "Menunggu cooldown admin", msg)
            if (!autoTriggered) showToast(msg)
            return
        }

        val root = rootInActiveWindow
        if (root == null) {
            if (!autoTriggered) showToast("Buka chat WhatsApp dengan pesan target dulu.")
            return
        }

        val targetNode = findLatestMessageNode(root)
        if (targetNode == null) {
            JPStore.addLog(this, "WARN", "JP gagal", "Node pesan terbaru tidak ditemukan di layar.")
            if (!autoTriggered) showToast("Pesan target tidak ditemukan di layar ini.")
            return
        }

        val adminId = admin.optString("id")
        val adminLabel = admin.optString("label", "Admin")
        val adminQuery = admin.optString("phoneOrName", adminLabel)

        val longClicked = performActionBubbleUp(targetNode, AccessibilityNodeInfo.ACTION_LONG_CLICK)
        if (!longClicked) {
            JPStore.addLog(this, "WARN", "Long-click gagal", "Pilih pesan secara manual lalu coba Forward.")
            if (!autoTriggered) showToast("Gagal memilih pesan. Tahan pesan lalu tekan JP.")
            return
        }

        JPStore.addLog(this, "JP", "Memulai forward JP", "Target admin: $adminLabel")

        // Step 2: Click Forward button on WhatsApp contextual toolbar
        handler.postDelayed({
            val r2 = rootInActiveWindow ?: return@postDelayed
            val fwdBtn = findByTextOrDesc(r2, listOf("Teruskan", "Forward"))
            if (fwdBtn == null || !performActionBubbleUp(fwdBtn, AccessibilityNodeInfo.ACTION_CLICK)) {
                JPStore.addLog(this, "WARN", "Tombol Teruskan tidak ketemu", "Lanjutkan manual dari toolbar WA.")
                showToast("Ketuk ikon Teruskan di atas layar WA.")
                return@postDelayed
            }

            // Step 3: Search admin name/number inside Forward picker
            handler.postDelayed({
                val r3 = rootInActiveWindow ?: return@postDelayed
                val searchBtn = findByTextOrDesc(r3, listOf("Cari", "Search"))
                if (searchBtn != null) {
                    performActionBubbleUp(searchBtn, AccessibilityNodeInfo.ACTION_CLICK)
                }
                handler.postDelayed({
                    val r4 = rootInActiveWindow ?: return@postDelayed
                    val searchInput = findEditableNode(r4)
                    if (searchInput != null) {
                        val args = Bundle().apply {
                            putCharSequence(
                                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                                adminQuery
                            )
                        }
                        searchInput.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                    }
                    // Step 4: Select first matching recipient & finalize only if found
                    handler.postDelayed({
                        val r5 = rootInActiveWindow ?: return@postDelayed
                        val contactRow = findByTextContains(r5, adminQuery)
                        if (contactRow != null && performActionBubbleUp(contactRow, AccessibilityNodeInfo.ACTION_CLICK)) {
                            JPStore.markAdminForwarded(this, adminId)
                            JPStore.lastCycleAtMs = System.currentTimeMillis()
                            JPStore.addLog(this, "JP_OK", "Admin dipilih: $adminLabel", "Cooldown aktif dimulai.")
                            if (JPStore.getConfig(this).optString("mode", "tanya_dulu") == "otomatis") {
                                handler.postDelayed({ clickSendButton() }, 500L)
                            } else {
                                showToast("Admin $adminLabel dipilih. Tekan Kirim untuk selesai.")
                            }
                        } else {
                            JPStore.addLog(this, "WARN", "Kontak tidak ketemu", "Nama/nomor '$adminQuery' tidak muncul di picker.")
                            showToast("Pilih '$adminLabel' secara manual di layar.")
                        }
                    }, 700L)
                }, 400L)
            }, 600L)
        }, 500L)
    }

    private fun clickSendButton(): Boolean {
        val root = rootInActiveWindow ?: return false
        val sendNode = findByTextOrDesc(root, listOf("Kirim", "Send"))
        return if (sendNode != null) {
            performActionBubbleUp(sendNode, AccessibilityNodeInfo.ACTION_CLICK)
        } else {
            false
        }
    }

    private fun performActionBubbleUp(node: AccessibilityNodeInfo?, action: Int): Boolean {
        var current = node
        var steps = 0
        while (current != null && steps < 6) {
            if (current.performAction(action)) return true
            current = current.parent
            steps++
        }
        return false
    }

    private fun readChatTitle(root: AccessibilityNodeInfo): String {
        val byId = listOf(
            "com.whatsapp:id/conversation_contact_name",
            "com.whatsapp.w4b:id/conversation_contact_name"
        )
        for (id in byId) {
            val found = root.findAccessibilityNodeInfosByViewId(id)
            if (!found.isNullOrEmpty()) {
                val txt = found[0].text?.toString()?.trim()
                if (!txt.isNullOrEmpty()) return txt
            }
        }
        return ""
    }

    private fun readVisibleMessages(root: AccessibilityNodeInfo): List<String> {
        val ids = listOf(
            "com.whatsapp:id/message_text",
            "com.whatsapp.w4b:id/message_text"
        )
        val out = mutableListOf<String>()
        for (id in ids) {
            val nodes = root.findAccessibilityNodeInfosByViewId(id)
            if (!nodes.isNullOrEmpty()) {
                for (n in nodes) {
                    val t = n.text?.toString()?.trim()
                    if (!t.isNullOrEmpty()) out.add(t)
                }
            }
        }
        if (out.isEmpty()) {
            collectFallbackTexts(root, out, 0)
        }
        return out.takeLast(12)
    }

    private fun findLatestMessageNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val ids = listOf(
            "com.whatsapp:id/message_text",
            "com.whatsapp.w4b:id/message_text"
        )
        for (id in ids) {
            val nodes = root.findAccessibilityNodeInfosByViewId(id)
            if (!nodes.isNullOrEmpty()) {
                return nodes.last()
            }
        }
        return null
    }

    private fun findEditableNode(node: AccessibilityNodeInfo, depth: Int = 0): AccessibilityNodeInfo? {
        if (depth > 12) return null
        if (node.isEditable || node.className?.toString() == "android.widget.EditText") {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val res = findEditableNode(child, depth + 1)
            if (res != null) return res
        }
        return null
    }

    private fun findByTextOrDesc(root: AccessibilityNodeInfo, targets: List<String>, depth: Int = 0): AccessibilityNodeInfo? {
        if (depth > 14) return null
        val t = root.text?.toString() ?: ""
        val d = root.contentDescription?.toString() ?: ""
        if (targets.any { t.equals(it, true) || d.equals(it, true) || d.contains(it, true) }) {
            return root
        }
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            val res = findByTextOrDesc(child, targets, depth + 1)
            if (res != null) return res
        }
        return null
    }

    private fun findByTextContains(root: AccessibilityNodeInfo, query: String, depth: Int = 0): AccessibilityNodeInfo? {
        if (depth > 14 || query.isBlank()) return null
        val t = root.text?.toString() ?: ""
        if (t.contains(query, ignoreCase = true) && !root.isEditable) {
            return root
        }
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            val res = findByTextContains(child, query, depth + 1)
            if (res != null) return res
        }
        return null
    }

    private fun collectFallbackTexts(node: AccessibilityNodeInfo, out: MutableList<String>, depth: Int) {
        if (depth > 10 || out.size >= 16) return
        val txt = node.text?.toString()?.trim()
        if (!txt.isNullOrEmpty() && txt.length >= 20 && !node.isEditable) {
            out.add(txt)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectFallbackTexts(child, out, depth + 1)
        }
    }

    private fun showToast(message: String) {
        handler.post {
            Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }
}
