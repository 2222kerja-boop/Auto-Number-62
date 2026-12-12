package com.example.autonumberchecker.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.example.autonumberchecker.data.NumberQueueManager
import com.example.autonumberchecker.data.NumberStatus
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest

class FloatingControlService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var overlayView: LinearLayout
    private lateinit var playPauseBtn: ImageButton
    private lateinit var numberInfoText: TextView
    private lateinit var statusInfoText: TextView

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        setupFloatingPillView()
        observeQueueState()
    }

    private fun startForegroundNotification() {
        val channelId = "floating_automation_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "AutoNumber AI +62 Kontrol",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
                .setContentTitle("AutoNumber AI +62 Aktif")
                .setContentText("Sinkron dengan WA Business & Gboard")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("AutoNumber AI +62 Aktif")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .build()
        }

        startForeground(1001, notification)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupFloatingPillView() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()

        overlayView = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(28).toFloat()
                setColor(Color.parseColor("#F00D1724"))
                setStroke(dp(1), Color.parseColor("#9938E8FF"))
            }
            elevation = dp(10).toFloat()
        }

        playPauseBtn = ImageButton(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setColorFilter(Color.parseColor("#05131D"))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#38E8FF"))
            }
            setImageResource(android.R.drawable.ic_media_play)
            setOnClickListener { toggleAutomation() }
        }

        val textContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(dp(135), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(10)
                marginEnd = dp(8)
            }
        }

        numberInfoText = TextView(this).apply {
            text = "Siap | 0/0"
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        statusInfoText = TextView(this).apply {
            text = "Prioritas SMS"
            setTextColor(Color.parseColor("#38E8FF"))
            textSize = 10f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        textContainer.addView(numberInfoText)
        textContainer.addView(statusInfoText)

        val closeBtn = ImageButton(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setColorFilter(Color.parseColor("#B0BEC5"))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#26FFFFFF"))
            }
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setOnClickListener {
                NumberQueueManager.setRunning(false, "Dihentikan")
                AutoScreenService.instance?.stopAutomationCycle()
                stopSelf()
            }
        }

        overlayView.addView(playPauseBtn)
        overlayView.addView(textContainer)
        overlayView.addView(closeBtn)

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(20)
            y = dp(120)
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        overlayView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager.updateViewLayout(overlayView, params)
                    true
                }
                else -> false
            }
        }

        windowManager.addView(overlayView, params)
    }

    fun openWhatsAppBusiness() {
        val launchIntent = packageManager.getLaunchIntentForPackage("com.whatsapp.w4b")
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            startActivity(launchIntent)
        } else {
            Toast.makeText(this, "WA Business tidak terpasang", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleAutomation() {
        val current = NumberQueueManager.state.value
        if (current.isRunning) {
            NumberQueueManager.setRunning(false, "Dijeda")
            AutoScreenService.instance?.stopAutomationCycle()
        } else {
            val service = AutoScreenService.instance
            if (service == null) {
                Toast.makeText(
                    this,
                    "Matikan lalu nyalakan ulang sakelar Aksesibilitas aplikasi ini!",
                    Toast.LENGTH_LONG
                ).show()
                NumberQueueManager.setRunning(false, "Aksesibilitas Mati")
                return
            }
            if (current.pendingCount == 0) {
                Toast.makeText(this, "Semua nomor sudah selesai!", Toast.LENGTH_SHORT).show()
                return
            }
            val selectedOrNext = current.currentItem
                ?: current.items.firstOrNull { it.status == NumberStatus.PENDING || it.status == NumberStatus.PROCESSING }
            if (selectedOrNext != null) {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("gboard_phone_number", selectedOrNext.cleanNumber))
            }
            NumberQueueManager.setRunning(true, "Membuka WA Business...")
            service.startAutomationCycle()
            openWhatsAppBusiness()
        }
    }

    private fun observeQueueState() {
        serviceScope.launch {
            NumberQueueManager.state.collectLatest { state ->
                val activeIndex = if (state.currentIndex in state.items.indices) {
                    state.currentIndex
                } else {
                    state.items.indexOfFirst { it.status == NumberStatus.PENDING || it.status == NumberStatus.PROCESSING }
                }
                val activeItem = state.items.getOrNull(activeIndex)
                val idxDisplay = if (activeItem != null && activeIndex >= 0) activeIndex + 1 else 0
                val currentNumDisplay = activeItem?.cleanNumber?.take(9) ?: "-"

                numberInfoText.text = "$currentNumDisplay | $idxDisplay/${state.totalCount}"
                statusInfoText.text = state.statusMessage

                if (state.isRunning) {
                    playPauseBtn.setImageResource(android.R.drawable.ic_media_pause)
                    playPauseBtn.setColorFilter(Color.WHITE)
                    (playPauseBtn.background as? GradientDrawable)?.setColor(Color.parseColor("#FF6D00"))
                } else {
                    playPauseBtn.setImageResource(android.R.drawable.ic_media_play)
                    playPauseBtn.setColorFilter(Color.parseColor("#05131D"))
                    (playPauseBtn.background as? GradientDrawable)?.setColor(Color.parseColor("#38E8FF"))
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        if (::overlayView.isInitialized) {
            windowManager.removeView(overlayView)
        }
    }
}
