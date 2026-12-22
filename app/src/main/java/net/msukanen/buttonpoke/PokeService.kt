package net.msukanen.buttonpoke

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

class PokeService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val windows by lazy { getSystemService(WindowManager::class.java) }

    private var bar: LinearLayout? = null
    private var toggle: Button? = null
    private var selection: View? = null
    private var armed = false
    private var templates = emptyList<Pair<Rule, Img>>()
    private var patterns = emptyList<Regex>()
    private val latch = Latch()
    private val scan = Runnable { scanOnce() }
    private var tapAttempts = 0

    override fun onServiceConnected() = showBar()

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        setArmed(false)
        selection?.let { windows.removeView(it) }
        bar?.let { windows.removeView(it) }
        worker.shutdown()
        super.onDestroy()
    }

    // --- scanning

    private fun setArmed(on: Boolean) {
        main.removeCallbacks(scan)
        if (on) {
            templates = Rule.all(this).mapNotNull { r -> r.bitmap()?.let { r to it.toImg() } }
            patterns = TextRules.all(this).mapNotNull(TextPattern::compile)
            if (templates.isEmpty() && patterns.isEmpty()) {
                return toast("No targets yet. Press + to capture one, or add text in the app.")
            }
            main.post(scan)
        }
        armed = on
        latch.reset()
        tapAttempts = 0
        toggle?.text = if (on) "■" else "▶"
    }

    private fun scanOnce() {
        if (!armed) return
        // Never poke our own UI: it shows thumbnails of the targets.
        if (MainActivity.visible) return next(SCAN_MS)
        val texts = patterns
        val pictures = templates
        // Text first: reading the view tree is much cheaper than a screenshot.
        worker.execute {
            val hit = findText(texts)
            main.post {
                if (!armed) return@post
                when {
                    hit != null -> handleHit(hit.exactCenterX(), hit.exactCenterY())
                    pictures.isEmpty() -> miss()
                    else -> scanPictures(pictures)
                }
            }
        }
    }

    private fun scanPictures(rules: List<Pair<Rule, Img>>) {
        screenshot(onFail = { next(SCAN_MS) }) { shot ->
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

    /** Bounds of the smallest visible view whose text or description matches. */
    private fun findText(patterns: List<Regex>): Rect? {
        if (patterns.isEmpty()) return null
        val root = rootInActiveWindow ?: return null
        var best: Rect? = null
        val todo = ArrayDeque(listOf(root))
        var budget = MAX_NODES
        while (todo.isNotEmpty() && budget-- > 0) {
            val node = todo.removeLast()
            for (i in 0 until node.childCount) node.getChild(i)?.let(todo::add)
            if (!node.isVisibleToUser) continue
            val labels = listOfNotNull(node.text, node.contentDescription)
            if (patterns.none { p -> labels.any { p.containsMatchIn(it) } }) continue
            val r = Rect().also(node::getBoundsInScreen)
            val b = best
            if (!r.isEmpty && (b == null || r.width() * r.height() < b.width() * b.height())) best = r
        }
        return best
    }

    private fun handleHit(x: Float, y: Float) {
        if (tapAttempts > 0) {
            if (tapAttempts < MAX_TAP_ATTEMPTS) {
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
                next(SCAN_MS)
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
        next(SCAN_MS)
    }

    private fun next(delay: Long) {
        main.removeCallbacks(scan)
        if (armed) main.postDelayed(scan, delay)
    }

    private fun tap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 60)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    /** [use] runs on the worker thread, [onFail] on the main thread. */
    private fun screenshot(onFail: () -> Unit, use: (Bitmap) -> Unit) {
        takeScreenshot(Display.DEFAULT_DISPLAY, worker, object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                val bitmap = result.hardwareBuffer.use { buffer ->
                    Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                }
                if (bitmap == null) main.post(onFail) else use(bitmap)
            }

            override fun onFailure(errorCode: Int) {
                Log.w(TAG, "screenshot failed: $errorCode")
                main.post(onFail)
            }
        })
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
        fun button(label: String, click: () -> Unit) = Button(this).apply {
            text = label
            minWidth = 0
            minimumWidth = 0
            alpha = 0.8f
            setOnClickListener { click() }
            setOnTouchListener(dragger(layout, lp))
            layout.addView(this, LinearLayout.LayoutParams(dp(48), dp(48)))
        }
        toggle = button("▶") { setArmed(!armed) }
        button("+") { capture() }
        windows.addView(layout, lp)
        bar = layout
    }

    /** Lets either button drag the bar out of the way; a touch that does not move is a click. */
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

    private companion object {
        const val TAG = "ButtonPoke"
        const val SCAN_MS = 700L
        const val COOLDOWN_MS = 3000L
        const val MAX_NODES = 3000
        const val VERIFY_DELAY_MS = 600L
        const val MAX_TAP_ATTEMPTS = 2
    }
}
