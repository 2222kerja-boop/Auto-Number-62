package com.example.autonumberchecker.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.autonumberchecker.data.NumberQueueManager
import com.example.autonumberchecker.data.NumberStatus
import com.example.autonumberchecker.data.PhoneItem
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean

class AutoScreenService : AccessibilityService() {

    companion object {
        var instance: AutoScreenService? = null
            private set

        private const val WA_REGULAR_PKG = "com.whatsapp"
        private val TARGET_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val isActionLocked = AtomicBoolean(false)

    // Nomor yang sedang aktif dikerjakan saat ini (jangan diganti di luar kotak input nomor)
    private var activeNumberItem: PhoneItem? = null

    // True hanya setelah nomor aktif diketik & tombol "Berikutnya" ditekan,
    // menandakan nomor tersebut sudah meninggalkan kotak input dan sedang diproses di layar berikut.
    private var hasSubmittedActiveNumber = false

    private var lastLaunchAttemptMs = 0L
    private var screenPollerJob: Job? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        serviceScope.cancel()
        return super.onUnbind(intent)
    }

    fun startAutomationCycle() {
        screenPollerJob?.cancel()
        isActionLocked.set(false)
        activeNumberItem = null
        hasSubmittedActiveNumber = false

        screenPollerJob = serviceScope.launch {
            while (isActive && NumberQueueManager.state.value.isRunning) {
                evaluateScreen()
                delay(450L)
            }
        }
    }

    fun stopAutomationCycle() {
        screenPollerJob?.cancel()
        isActionLocked.set(false)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (!NumberQueueManager.state.value.isRunning) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return
        if (pkg !in TARGET_PACKAGES && !isHomeOrLauncher(pkg)) return

        evaluateScreen()
    }

    override fun onInterrupt() {
        stopAutomationCycle()
    }

    private fun isHomeOrLauncher(pkg: String): Boolean {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolveInfo = packageManager.resolveActivity(homeIntent, 0)
        val launcherPkg = resolveInfo?.activityInfo?.packageName
        return pkg == launcherPkg || pkg.contains("launcher", ignoreCase = true)
    }

    private fun isUserInsideTargetApp(): Boolean {
        val activePkg = rootInActiveWindow?.packageName?.toString()
        if (activePkg in TARGET_PACKAGES) return true
        return windows.any { it.root?.packageName?.toString() in TARGET_PACKAGES }
    }

    private fun openWhatsAppIfNeeded() {
        val now = System.currentTimeMillis()
        if (now - lastLaunchAttemptMs < 1800L) return
        lastLaunchAttemptMs = now

        val intent = packageManager.getLaunchIntentForPackage(WA_REGULAR_PKG)
            ?: packageManager.getLaunchIntentForPackage("com.whatsapp.w4b")
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            startActivity(intent)
        }
    }

    private fun getTargetAppRoots(): List<AccessibilityNodeInfo> {
        val result = mutableListOf<AccessibilityNodeInfo>()
        val active = rootInActiveWindow
        if (active != null && active.packageName?.toString() in TARGET_PACKAGES) {
            result.add(active)
        }
        for (window in windows) {
            val root = window.root ?: continue
            val pkg = root.packageName?.toString() ?: continue
            if (pkg in TARGET_PACKAGES && result.none { it == root }) {
                result.add(root)
            }
        }
        return result
    }

    private fun findNodeInTargetWindows(keywords: List<String>, exactMatch: Boolean = false): AccessibilityNodeInfo? {
        for (root in getTargetAppRoots()) {
            val found = findNodeByText(root, keywords, exactMatch)
            if (found != null) return found
        }
        return null
    }

    private fun hasTextInTargetWindows(keywords: List<String>): Boolean {
        return findNodeInTargetWindows(keywords, exactMatch = false) != null
    }

    private fun syncClipboardForGboard(number: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("gboard_phone_number", number))
    }

    private fun evaluateScreen() {
        if (!NumberQueueManager.state.value.isRunning) return
        if (isActionLocked.get()) return

        // Jika di luar WhatsApp, buka WA saja tanpa mengganti nomor aktif
        if (!isUserInsideTargetApp()) {
            NumberQueueManager.updateStatusMessage("Membuka WhatsApp...")
            executeLockedAction(250L) {
                openWhatsAppIfNeeded()
            }
            return
        }

        val appRoots = getTargetAppRoots()
        if (appRoots.isEmpty()) return

        // 1. Layar "Login tidak tersedia untuk saat ini" -> tekan kembali / back (tidak ganti nomor di sini)
        val isLoginUnavailable = hasTextInTargetWindows(
            listOf(
                "Login tidak tersedia untuk saat ini",
                "Login tidak tersedia",
                "tidak bisa memasukkan Anda saat ini"
            )
        )
        if (isLoginUnavailable) {
            val actionDelay = NumberQueueManager.state.value.actionDelayMillis.coerceIn(150L, 1000L)
            executeLockedAction(actionDelay) {
                NumberQueueManager.updateStatusMessage("Login diblokir, kembali...")
                performGlobalAction(GLOBAL_ACTION_BACK)
            }
            return
        }

        // 2. Pesan batas percobaan baru-baru ini -> klik "Nomor telepon salah?" / "Nomor salah?" (tidak ganti nomor di sini)
        val hasRecentAttemptNotice = hasTextInTargetWindows(
            listOf(
                "mencoba mendaftarkan",
                "harap tunggu sebelum meminta kode",
                "tidak bisa mengirim sms berisi kode karena anda baru-baru ini mendaftarkan",
                "baru-baru ini mendaftarkan"
            )
        )
        val wrongPhoneNode = findNodeInTargetWindows(
            listOf("Nomor telepon salah?", "Nomor telepon salah", "Nomor salah?", "Nomor salah")
        )
        if (hasRecentAttemptNotice && wrongPhoneNode != null) {
            val actionDelay = NumberQueueManager.state.value.actionDelayMillis.coerceIn(150L, 1000L)
            executeLockedAction(actionDelay) {
                NumberQueueManager.updateStatusMessage("Klik Nomor telepon salah?...")
                clickNodeOrTap(wrongPhoneNode)
            }
            return
        }

        // 3. Pilihan "Terima SMS" dan tombol "Lanjut" (tidak ganti nomor di sini)
        val smsOptionNode = findNodeInTargetWindows(listOf("Terima SMS", "Receive SMS"))
        val isChooseMethodSheet = smsOptionNode != null ||
                hasTextInTargetWindows(listOf("Pilih cara memverifikasi", "Choose a way to verify"))
        if (isChooseMethodSheet) {
            val actionDelay = NumberQueueManager.state.value.actionDelayMillis.coerceIn(150L, 1000L)
            executeLockedAction(actionDelay) {
                val freshSmsNode = findNodeInTargetWindows(listOf("Terima SMS", "Receive SMS"))
                if (freshSmsNode != null) {
                    NumberQueueManager.updateStatusMessage("Klik Terima SMS...")
                    clickNodeOrTap(freshSmsNode)
                    delay(250L)
                }
                val lanjutBtn = findNodeInTargetWindows(listOf("Lanjut", "Continue", "Next"), exactMatch = true)
                    ?: findNodeInTargetWindows(listOf("Lanjut", "Continue", "Next"))
                if (lanjutBtn != null) {
                    NumberQueueManager.updateStatusMessage("Klik Lanjut...")
                    clickNodeOrTap(lanjutBtn)
                }
            }
            return
        }

        // 4. Tombol "Verifikasi dengan cara lain" (tidak ganti nomor di sini)
        val verifyAnotherWayBtn = findNodeInTargetWindows(
            listOf("Verifikasi dengan cara lain", "Verify another way", "Try another way")
        )
        if (verifyAnotherWayBtn != null) {
            val actionDelay = NumberQueueManager.state.value.actionDelayMillis.coerceIn(150L, 1000L)
            executeLockedAction(actionDelay) {
                NumberQueueManager.updateStatusMessage("Klik verifikasi lain...")
                clickNodeOrTap(verifyAnotherWayBtn)
            }
            return
        }

        // 5. Pop-up konfirmasi nomor: klik Ya / OK saja (tidak ganti nomor di sini)
        val isConfirmPopup = hasTextInTargetWindows(
            listOf(
                "Apakah ini nomor yang benar",
                "Apakah nomor ini benar",
                "Is this the correct number",
                "Kami akan memverifikasi",
                "We will be verifying"
            )
        )
        if (isConfirmPopup) {
            val confirmBtn = findNodeInTargetWindows(listOf("Ya", "Yes", "Oke", "OK"), exactMatch = true)
                ?: findNodeInTargetWindows(listOf("Ya", "Yes", "Oke", "OK"))
            if (confirmBtn != null) {
                executeLockedAction(200L) {
                    NumberQueueManager.updateStatusMessage("Konfirmasi nomor...")
                    clickNodeOrTap(confirmBtn)
                }
                return
            }
        }

        // 6. Layar pembuka WhatsApp ("Setuju dan lanjutkan") (tidak ganti nomor di sini)
        val isPhoneScreenTitle = hasTextInTargetWindows(listOf("Masukkan nomor telepon", "Enter your phone number"))
        if (!isPhoneScreenTitle) {
            val enterBtn = findNodeInTargetWindows(
                listOf("Setuju dan lanjutkan", "Agree and continue")
            )
            if (enterBtn != null) {
                executeLockedAction(250L) {
                    NumberQueueManager.updateStatusMessage("Masuk ke layar nomor...")
                    clickNodeOrTap(enterBtn)
                }
                return
            }
        }

        // 7. HANYA di kotak memasukkan nomor telepon: kelola & ganti nomor secara stabil
        if (isPhoneScreenTitle) {
            var phoneEditText: AccessibilityNodeInfo? = null
            for (r in appRoots) {
                phoneEditText = findPhoneEditText(r)
                if (phoneEditText != null) break
            }
            val nextBtn = findNodeInTargetWindows(listOf("Berikutnya", "Lanjut", "Next"), exactMatch = true)
                ?: findNodeInTargetWindows(listOf("Berikutnya", "Lanjut", "Next"))

            if (phoneEditText != null && nextBtn != null) {
                val actionDelay = NumberQueueManager.state.value.actionDelayMillis
                executeLockedAction(150L) {
                    // Nomor sebelumnya sudah dikirim ke "Berikutnya" dan kini kembali ke kotak input ->
                    // tandai SKIPPED dan geser indeks ke nomor berikutnya tepat di kotak input
                    if (activeNumberItem != null && hasSubmittedActiveNumber) {
                        NumberQueueManager.markCurrentAs(NumberStatus.SKIPPED, "Ganti nomor")
                        activeNumberItem = null
                        hasSubmittedActiveNumber = false
                    }

                    // Gunakan nomor aktif yang sedang berjalan jika belum disubmit;
                    // jika belum ada nomor aktif (awal atau baru skip), ambil nomor berurutan berikutnya
                    val item = activeNumberItem ?: NumberQueueManager.acquireNextSequential()
                    if (item == null) {
                        NumberQueueManager.setRunning(false, "Selesai (Antrean habis)")
                        return@executeLockedAction
                    }

                    activeNumberItem = item
                    syncClipboardForGboard(item.cleanNumber)
                    NumberQueueManager.updateStatusMessage("Ketik ${item.cleanNumber}...")

                    inputSingleFieldClean(phoneEditText, item.cleanNumber)
                    delay(actionDelay.coerceAtMost(500L))

                    // Tandai sudah disubmit tepat sebelum menekan "Berikutnya"
                    hasSubmittedActiveNumber = true
                    val freshNextBtn = findNodeInTargetWindows(listOf("Berikutnya", "Lanjut", "Next"), exactMatch = true)
                        ?: nextBtn
                    clickNodeOrTap(freshNextBtn)

                    // Beri jeda singkat agar layar sempat berpindah dari kotak input nomor
                    // sebelum loop polling mengevaluasi layar berikutnya
                    delay(650L)
                }
            }
        }
    }

    private fun executeLockedAction(delayMs: Long, block: suspend () -> Unit) {
        if (!isActionLocked.compareAndSet(false, true)) return
        serviceScope.launch {
            try {
                if (delayMs > 0L) delay(delayMs)
                if (NumberQueueManager.state.value.isRunning) {
                    block()
                }
            } finally {
                isActionLocked.set(false)
            }
        }
    }

    private fun findPhoneEditText(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        val editTexts = mutableListOf<AccessibilityNodeInfo>()

        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val className = node.className?.toString() ?: ""
            if (node.isVisibleToUser && (className.contains("EditText") || node.isEditable)) {
                val txt = node.text?.toString()?.lowercase() ?: ""
                if (!txt.contains("indonesia")) {
                    editTexts.add(node)
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }

        if (editTexts.isEmpty()) return null

        return editTexts.maxByOrNull { node ->
            val rect = Rect()
            node.getBoundsInScreen(rect)
            rect.width()
        }
    }

    private suspend fun inputSingleFieldClean(node: AccessibilityNodeInfo, number: String) {
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        delay(100L)

        val clearArgs = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
        }
        node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, clearArgs)
        delay(80L)

        val setArgs = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, number)
        }
        val setSuccess = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, setArgs)
        delay(120L)

        node.refresh()
        val currentDigits = node.text?.toString()?.replace(Regex("[^0-9]"), "") ?: ""
        val digitsWithoutPrefix = currentDigits.removePrefix("62")

        if (!setSuccess || digitsWithoutPrefix.isEmpty()) {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("phone_number", number)
            clipboard.setPrimaryClip(clip)
            node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }
    }

    private fun findNodeByText(
        root: AccessibilityNodeInfo,
        keywords: List<String>,
        exactMatch: Boolean = false
    ): AccessibilityNodeInfo? {
        for (keyword in keywords) {
            val matches = root.findAccessibilityNodeInfosByText(keyword)
            if (!matches.isNullOrEmpty()) {
                for (match in matches) {
                    if (!match.isVisibleToUser) continue
                    if (exactMatch) {
                        val nodeTxt = match.text?.toString()?.trim() ?: ""
                        if (nodeTxt.equals(keyword, ignoreCase = true)) return match
                    } else {
                        return match
                    }
                }
            }
        }
        return null
    }

    private fun clickNodeOrTap(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isClickable) {
                val clicked = current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (clicked) return true
            }
            current = current.parent
        }

        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (rect.width() > 0 && rect.height() > 0) {
            val path = Path().apply {
                moveTo(rect.centerX().toFloat(), rect.centerY().toFloat())
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 50L)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            return dispatchGesture(gesture, null, null)
        }
        return false
    }
}
