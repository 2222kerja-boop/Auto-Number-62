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

        private const val W4B_PACKAGE = "com.whatsapp.w4b"
        private val TARGET_PACKAGES = setOf("com.whatsapp.w4b", "com.whatsapp")
        private const val RELAUNCH_COOLDOWN_MS = 2500L
    }

    private enum class StepState {
        IDLE,
        WAITING_FOR_PHONE_SCREEN,
        INPUTTING_NUMBER,
        PROCEEDING_TO_OTP,
        AT_OTP_SCREEN
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val isActionLocked = AtomicBoolean(false)
    private var currentStep = StepState.IDLE
    private var activePhoneItem: PhoneItem? = null
    private var otpWatchJob: Job? = null
    private var screenPollerJob: Job? = null
    private var lastRelaunchTimeMs = 0L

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
        otpWatchJob?.cancel()
        screenPollerJob?.cancel()
        isActionLocked.set(false)
        currentStep = StepState.WAITING_FOR_PHONE_SCREEN
        activePhoneItem = null
        lastRelaunchTimeMs = 0L

        screenPollerJob = serviceScope.launch {
            while (isActive && NumberQueueManager.state.value.isRunning) {
                evaluateTargetAppScreen()
                delay(350L)
            }
        }
    }

    fun stopAutomationCycle() {
        otpWatchJob?.cancel()
        screenPollerJob?.cancel()
        currentStep = StepState.IDLE
        isActionLocked.set(false)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (!NumberQueueManager.state.value.isRunning) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return

        if (event.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) {
            val notifText = event.text?.joinToString(" ")?.lowercase().orEmpty()
            if (notifText.contains("nomor belum diverifikasi") || notifText.contains("number not verified")) {
                triggerOpenWaBusinessIfNeeded("Notifikasi belum diverifikasi -> Buka WA Business...")
                return
            }
        }

        if (pkg !in TARGET_PACKAGES && pkg != "com.android.systemui") return
        evaluateTargetAppScreen()
    }

    override fun onInterrupt() {
        stopAutomationCycle()
    }

    private fun hasUnverifiedNotificationVisible(): Boolean {
        val keywords = listOf("Nomor belum diverifikasi", "Ketuk untuk memverifikasi", "Number not verified")
        for (window in windows) {
            val root = window.root ?: continue
            if (findNodeByText(root, keywords, exactMatch = false) != null) {
                return true
            }
        }
        return false
    }

    private fun triggerOpenWaBusinessIfNeeded(statusMsg: String) {
        if (!NumberQueueManager.state.value.isRunning) return
        val now = System.currentTimeMillis()
        if (now - lastRelaunchTimeMs < RELAUNCH_COOLDOWN_MS) return
        lastRelaunchTimeMs = now

        otpWatchJob?.cancel()
        currentStep = StepState.WAITING_FOR_PHONE_SCREEN
        NumberQueueManager.updateStatusMessage(statusMsg)

        val launchIntent = packageManager.getLaunchIntentForPackage(W4B_PACKAGE)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            startActivity(launchIntent)
        }
    }

    private fun isUserInsideTargetApp(): Boolean {
        val activePkg = rootInActiveWindow?.packageName?.toString()
        if (activePkg in TARGET_PACKAGES) return true
        return windows.any { it.root?.packageName?.toString() in TARGET_PACKAGES }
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

    private fun evaluateTargetAppScreen() {
        if (!NumberQueueManager.state.value.isRunning) return
        if (isActionLocked.get()) return

        // Jika berada di luar WA Business/WA dan muncul notifikasi "Nomor belum diverifikasi" (atau sudah kembali ke home screen)
        if (!isUserInsideTargetApp()) {
            otpWatchJob?.cancel()
            if (hasUnverifiedNotificationVisible()) {
                triggerOpenWaBusinessIfNeeded("Belum diverifikasi -> Buka WA Business...")
            } else {
                NumberQueueManager.updateStatusMessage("Menunggu di WA...")
            }
            return
        }

        val appRoots = getTargetAppRoots()
        if (appRoots.isEmpty()) return

        // 1. Deteksi blokir login -> tandai skip lalu buka ulang WA Business
        val isBlockedScreen = hasTextInTargetWindows(
            listOf(
                "Login tidak tersedia untuk saat ini",
                "Login tidak tersedia",
                "tidak bisa memasukkan Anda saat ini",
                "coba lagi nanti",
                "try again later"
            )
        )
        if (isBlockedScreen) {
            executeLockedAction(200L) {
                advanceToNextNumber("Skip: Login diblokir")
                triggerOpenWaBusinessIfNeeded("Login diblokir -> Buka WA Business...")
            }
            return
        }

        // 2. Jika terlihat "Verifikasi dengan cara lain", langsung klik setelah jeda
        val verifyAnotherWayBtn = findNodeInTargetWindows(
            listOf("Verifikasi dengan cara lain", "Verify another way", "Try another way")
        )
        if (verifyAnotherWayBtn != null) {
            val actionDelay = NumberQueueManager.state.value.actionDelayMillis.coerceIn(150L, 1000L)
            executeLockedAction(actionDelay) {
                NumberQueueManager.updateStatusMessage("Klik verifikasi lain...")
                clickNodeOrTap(verifyAnotherWayBtn)
                currentStep = StepState.PROCEEDING_TO_OTP
            }
            return
        }

        // 3. Layar kotak OTP
        val isOtpBoxScreen = hasTextInTargetWindows(
            listOf(
                "Masukkan kode", "Enter the code",
                "Kode 6 digit", "6-digit code",
                "Kirim ulang SMS", "Resend SMS",
                "Tidak menerima kode", "Didn't receive a code"
            )
        )
        if (isOtpBoxScreen) {
            if (currentStep != StepState.AT_OTP_SCREEN) {
                currentStep = StepState.AT_OTP_SCREEN
                NumberQueueManager.updateStatusMessage("Di kotak OTP...")
                startOtpCheckWindow()
            }
            return
        }

        // 4. Pilihan "Masukkan nomor lain"
        val otherNumberBtn = findNodeInTargetWindows(
            listOf("Masukkan nomor lain", "Enter another number", "Gunakan nomor lain")
        )
        if (hasTextInTargetWindows(listOf("Lanjutkan dengan", "Continue with")) && otherNumberBtn != null) {
            executeLockedAction(250L) {
                NumberQueueManager.updateStatusMessage("Pilih nomor lain...")
                clickNodeOrTap(otherNumberBtn)
                currentStep = StepState.WAITING_FOR_PHONE_SCREEN
            }
            return
        }

        // 5. Pop-up konfirmasi nomor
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
                    currentStep = StepState.PROCEEDING_TO_OTP
                }
                return
            }
        }

        // 6. Pilih metode SMS
        val smsOptionNode = findNodeInTargetWindows(listOf("Terima SMS", "Receive SMS"))
        val isChooseMethodSheet = smsOptionNode != null ||
                hasTextInTargetWindows(listOf("Pilih cara memverifikasi", "Choose a way to verify"))

        if (isChooseMethodSheet) {
            executeLockedAction(250L) {
                if (smsOptionNode != null) {
                    NumberQueueManager.updateStatusMessage("Pilih Terima SMS...")
                    clickNodeOrTap(smsOptionNode)
                    delay(300L)
                }
                val lanjutBtn = findNodeInTargetWindows(listOf("Lanjut", "Continue", "Next"), exactMatch = true)
                    ?: findNodeInTargetWindows(listOf("Lanjut", "Continue", "Next"))
                if (lanjutBtn != null) {
                    NumberQueueManager.updateStatusMessage("Ketuk Lanjut...")
                    clickNodeOrTap(lanjutBtn)
                }
                currentStep = StepState.PROCEEDING_TO_OTP
            }
            return
        }

        // 7. Layar pembuka WhatsApp
        val isPhoneScreenTitle = hasTextInTargetWindows(listOf("Masukkan nomor telepon", "Enter your phone number"))
        if (!isPhoneScreenTitle) {
            val enterBtn = findNodeInTargetWindows(
                listOf("Setuju dan lanjutkan", "Agree and continue")
            )
            if (enterBtn != null) {
                executeLockedAction(250L) {
                    NumberQueueManager.updateStatusMessage("Masuk ke layar nomor...")
                    clickNodeOrTap(enterBtn)
                    currentStep = StepState.WAITING_FOR_PHONE_SCREEN
                }
                return
            }
        }

        // 8. Layar input nomor telepon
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
                    if (activePhoneItem != null && currentStep != StepState.INPUTTING_NUMBER) {
                        NumberQueueManager.markCurrentAs(NumberStatus.SKIPPED, "Ganti nomor berikut")
                        activePhoneItem = null
                    }

                    val item = activePhoneItem ?: NumberQueueManager.acquireNextPending()
                    if (item == null) {
                        NumberQueueManager.setRunning(false, "Selesai (Antrean habis)")
                        currentStep = StepState.IDLE
                        return@executeLockedAction
                    }

                    activePhoneItem = item
                    currentStep = StepState.INPUTTING_NUMBER
                    syncClipboardForGboard(item.cleanNumber)
                    NumberQueueManager.updateStatusMessage("Ketik ${item.cleanNumber}...")

                    inputSingleFieldClean(phoneEditText, item.cleanNumber)
                    delay(actionDelay.coerceAtMost(500L))

                    val freshNextBtn = findNodeInTargetWindows(listOf("Berikutnya", "Lanjut", "Next"), exactMatch = true)
                        ?: nextBtn
                    clickNodeOrTap(freshNextBtn)

                    currentStep = StepState.PROCEEDING_TO_OTP
                }
            }
        }
    }

    private fun startOtpCheckWindow() {
        otpWatchJob?.cancel()
        otpWatchJob = serviceScope.launch {
            val maxSec = NumberQueueManager.state.value.otpTimeoutSeconds.coerceIn(3, 20)
            for (sec in maxSec downTo 1) {
                if (!NumberQueueManager.state.value.isRunning || !isUserInsideTargetApp()) return@launch
                NumberQueueManager.updateStatusMessage("Cek OTP (${sec}d)...")
                if (hasTextInTargetWindows(listOf("Login tidak tersedia untuk saat ini", "Login tidak tersedia"))) {
                    advanceToNextNumber("Skip: Login diblokir")
                    triggerOpenWaBusinessIfNeeded("Login diblokir -> Buka WA Business...")
                    return@launch
                }
                delay(1000L)
            }
            if (NumberQueueManager.state.value.isRunning &&
                isUserInsideTargetApp() &&
                currentStep == StepState.AT_OTP_SCREEN
            ) {
                advanceToNextNumber("Skip: Timeout OTP")
            }
        }
    }

    private suspend fun advanceToNextNumber(reason: String) {
        otpWatchJob?.cancel()
        NumberQueueManager.markCurrentAs(NumberStatus.SKIPPED, reason)
        activePhoneItem = null

        val nextPending = NumberQueueManager.state.value.items.firstOrNull { it.status == NumberStatus.PENDING }
        if (nextPending != null) {
            syncClipboardForGboard(nextPending.cleanNumber)
        } else {
            NumberQueueManager.setRunning(false, "Selesai (Antrean habis)")
            currentStep = StepState.IDLE
            return
        }

        currentStep = StepState.WAITING_FOR_PHONE_SCREEN
        delay(200L)
        evaluateTargetAppScreen()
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
