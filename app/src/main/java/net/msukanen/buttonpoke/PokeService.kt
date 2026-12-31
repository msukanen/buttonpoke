package net.msukanen.buttonpoke

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import java.util.concurrent.Executors
import kotlin.math.abs

@SuppressLint("InappropriateAccessibilityService", "AccessibilityPolicy")
class PokeService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val windows by lazy { getSystemService(WindowManager::class.java) }

    private var bar: LinearLayout? = null
    private var toggle: Button? = null
    private var selection: View? = null
    private var armed = false
    private var templates = emptyList<Pair<Rule, Img>>()
    private val latch = Latch()
    private val scan = Runnable { scanOnce() }
    private var tapAttempts = 0

    private var screenshotInProgress = false
    private val screenshotTimeout = Runnable {
        if (screenshotInProgress) {
            Log.w(TAG, "Screenshot callback timed out, resetting guard")
            screenshotInProgress = false
            next(PokeSettings.scanDelay(this))
        }
    }

    override fun onServiceConnected() {
        instance = this
        if (!notificationsAllowed()) return shutDown()
        startForegroundNotification()
        showBar()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    /** The service cannot run without its notification, so it switches itself off instead. */
    fun shutDown() {
        toast(getString(R.string.toast_need_notifications))
        disableSelf()
    }

    private fun notificationsAllowed() = getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    override fun onDestroy() {
        if (instance === this) instance = null
        setArmed(false)
        main.removeCallbacks(screenshotTimeout)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Exception) {}
        try { selection?.let { windows.removeView(it) } } catch (_: Exception) {}
        try { bar?.let { windows.removeView(it) } } catch (_: Exception) {}
        try { worker.shutdown() } catch (_: Exception) {}
        super.onDestroy()
    }

    /**
     * Runs the service in the foreground. As a plain background service it got killed for low memory
     * when the phone was busy (Android Auto, video, the app being tapped); a foreground service is
     * not evicted that way. That is why the notification, and so its permission, is mandatory.
     */
    private fun startForegroundNotification() {
        val channelId = "buttonpoke_service"
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            channelId,
            "ButtonPoke Service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps ButtonPoke active during screen monitoring"
        }
        manager?.createNotificationChannel(channel)

        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, notificationIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = Notification.Builder(this, channelId)
            .setContentTitle("ButtonPoke Active")
            .setContentText("Running in background")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()

        try {
            startForeground(1, notification)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start foreground: ${e.message}")
        }
    }

    // --- scanning

    private fun buttonBackground(color: Int): android.graphics.drawable.GradientDrawable {
        return android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            setColor(color)
            setStroke(dp(2), android.graphics.Color.BLACK)
            cornerRadius = dp(6).toFloat()
        }
    }

    private fun setArmed(on: Boolean) {
        main.removeCallbacks(scan)
        main.removeCallbacks(screenshotTimeout)
        screenshotInProgress = false
        if (on) {
            if (!notificationsAllowed()) return shutDown()
            templates = Rule.all(this).mapNotNull { r -> r.bitmap()?.let { r to it.toImg() } }
            if (templates.isEmpty()) {
                return toast(getString(R.string.toast_no_targets))
            }
            main.post(scan)
        }
        armed = on
        latch.reset()
        tapAttempts = 0
        toggle?.text = if (on) "■" else "▶"
        toggle?.background = buttonBackground(if (on) 0xFFc62828.toInt() else 0xFF2e7d32.toInt())
    }

    private fun scanOnce() {
        if (!armed) return
        // Never poke our own UI: it shows thumbnails of the targets.
        if (MainActivity.visible) return next(PokeSettings.scanDelay(this))
        val pictures = templates
        if (pictures.isEmpty()) return miss()

        if (screenshotInProgress) {
            return next(PokeSettings.scanDelay(this))
        }

        screenshotInProgress = true
        main.postDelayed(screenshotTimeout, 1500L)

        scanPictures(pictures)
    }

    private fun scanPictures(rules: List<Pair<Rule, Img>>) {
        screenshot(onFail = { next(PokeSettings.scanDelay(this)) }) { shot ->
            val screen = shot.toImg()
            val hit = rules.firstNotNullOfOrNull { (rule, t) ->
                val margin = screen.w / 10
                val area = if (rule.anywhere) Area(0, 0, screen.w, screen.h)
                else Area(rule.x - margin, rule.y - margin, rule.x + margin, rule.y + margin)
                Matcher.find(screen, t, area)?.let { it to t }
            }
            main.post {
                if (!armed) return@post
                if (hit == null) return@post miss()
                val (m, t) = hit
                Log.i(TAG, "picture at ${m.x},${m.y} score=${m.score} colorDiff=${m.colorDiff}")
                handleHit(m.x + t.w / 2f, m.y + t.h / 2f)
            }
        }
    }

    private fun handleHit(x: Float, y: Float) {
        val maxAttempts = PokeSettings.getMaxAttempts(this)
        if (tapAttempts > 0) {
            if (tapAttempts < maxAttempts) {
                Log.i(TAG, "target still present, re-tap (${tapAttempts + 1}) at $x,$y")
                tap(x, y)
                tapAttempts++
                next(VERIFY_DELAY_MS)
            } else {
                Log.i(TAG, "target still present after max attempts, cooling down")
                tapAttempts = 0
                latch.miss()
                next(COOLDOWN_MS)
            }
        } else {
            if (latch.hit()) {
                Log.i(TAG, "initial tap at $x,$y")
                tap(x, y)
                tapAttempts = 1
                next(VERIFY_DELAY_MS)
            } else {
                next(PokeSettings.scanDelay(this))
            }
        }
    }

    private fun miss() {
        if (tapAttempts > 0) {
            Log.i(TAG, "target disappeared successfully after tap")
            tapAttempts = 0
            latch.miss()
        } else {
            latch.miss()
        }
        next(PokeSettings.scanDelay(this))
    }

    private fun next(delay: Long) {
        main.removeCallbacks(scan)
        if (armed) {
            Log.d(TAG, "next scan in $delay ms")
            main.postDelayed(scan, delay)
        }
    }

    private fun tap(x: Float, y: Float) {
        try {
            val path = Path().apply { moveTo(x, y) }
            val stroke = GestureDescription.StrokeDescription(path, 0, 60)
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
        } catch (e: Exception) {
            Log.w(TAG, "tap exception: ${e.message}")
        }
    }

    /** [use] runs on the worker thread, [onFail] on the main thread. */
    private fun screenshot(onFail: () -> Unit, use: (Bitmap) -> Unit) {
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, worker, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    main.removeCallbacks(screenshotTimeout)
                    screenshotInProgress = false
                    val bitmap = result.hardwareBuffer.use { buffer ->
                        Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                    }
                    if (bitmap == null) main.post(onFail) else use(bitmap)
                }

                override fun onFailure(errorCode: Int) {
                    main.removeCallbacks(screenshotTimeout)
                    screenshotInProgress = false
                    Log.w(TAG, "screenshot failed: $errorCode")
                    main.post(onFail)
                }
            })
        } catch (e: Exception) {
            main.removeCallbacks(screenshotTimeout)
            screenshotInProgress = false
            Log.w(TAG, "screenshot exception: ${e.message}")
            main.post(onFail)
        }
    }

    // --- capturing a new target

    private fun capture() {
        if (selection != null) return
        setArmed(false)
        bar?.visibility = View.INVISIBLE
        // Give the bar a moment to disappear from the screen.
        main.postDelayed({
            screenshot(onFail = {
                bar?.visibility = View.VISIBLE
                toast("Screenshot failed, try again.")
            }) { shot -> main.post { showSelection(shot) } }
        }, 400)
    }

    private fun showSelection(shot: Bitmap) {
        val view = SelectionView(this, shot) { rect -> finishSelection(shot, rect) }
        val lp = overlayParams(WindowManager.LayoutParams.MATCH_PARENT).apply {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        windows.addView(view, lp)
        selection = view
    }

    private fun finishSelection(shot: Bitmap, rect: Rect?) {
        selection?.let { windows.removeView(it) }
        selection = null
        bar?.visibility = View.VISIBLE
        if (rect == null) return
        val crop = Bitmap.createBitmap(shot, rect.left, rect.top, rect.width(), rect.height())
        if (!Matcher.hasDetail(crop.toImg())) return toast("Too plain to recognise. Include some text or an edge.")
        Rule.add(this, crop, rect.left, rect.top)
        toast("Target saved. Press ▶ to start.")
    }

    // --- floating bar

    @SuppressLint("SetTextI18n")
    private fun showBar() {
        val lp = overlayParams(WindowManager.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.TOP or Gravity.START
            y = resources.displayMetrics.heightPixels / 3
        }
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun button(label: String, topPaddingDp: Int, bgColor: Int, click: () -> Unit) = Button(this).apply {
            text = label
            textSize = 24f
            setPadding(0, -dp(topPaddingDp), 0, 0)
            gravity = Gravity.CENTER
            background = buttonBackground(bgColor)
            setTextColor(android.graphics.Color.WHITE)
            minWidth = 0
            minimumWidth = 0
            alpha = 0.9f
            setOnClickListener { click() }
            setOnTouchListener(dragger(layout, lp))
            layout.addView(this, LinearLayout.LayoutParams(dp(48), dp(48)))
        }
        toggle = button("▶", 3, 0xFF2e7d32.toInt()) { setArmed(!armed) }
        button("+", 2, 0xFF424242.toInt()) { capture() }
        windows.addView(layout, lp)
        bar = layout
    }

    /** Allows either button to drag the bar out of the way; a touch that does not move is a click. */
    private fun dragger(root: View, lp: WindowManager.LayoutParams) = object : View.OnTouchListener {
        var downX = 0f
        var downY = 0f
        var baseX = 0
        var baseY = 0
        var moved = false

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    baseX = lp.x
                    baseY = lp.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val slop = ViewConfiguration.get(v.context).scaledTouchSlop
                    if (abs(e.rawX - downX) > slop || abs(e.rawY - downY) > slop) moved = true
                    if (moved) {
                        lp.x = baseX + (e.rawX - downX).toInt()
                        lp.y = baseY + (e.rawY - downY).toInt()
                        windows.updateViewLayout(root, lp)
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) v.performClick()
            }
            return true
        }
    }

    private fun overlayParams(size: Int) = WindowManager.LayoutParams(
        size,
        size,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    )

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    companion object {
        @Volatile
        var instance: PokeService? = null
            private set
        private const val TAG = "ButtonPoke"
        private const val COOLDOWN_MS = 3000L
        private const val VERIFY_DELAY_MS = 600L
    }
}
