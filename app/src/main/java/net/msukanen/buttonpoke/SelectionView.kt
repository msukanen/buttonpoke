package net.msukanen.buttonpoke

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View

/** Shows a frozen screenshot; drag a rectangle over the thing to look for. */
@SuppressLint("ViewConstructor")
class SelectionView(
    context: Context,
    private val shot: Bitmap,
    private val done: (Rect?) -> Unit,
) : View(context) {
    private val paint = Paint()
    private val origin = IntArray(2)
    private var startX = 0
    private var startY = 0
    private var sel = Rect()

    override fun onDraw(canvas: Canvas) {
        getLocationOnScreen(origin)
        canvas.translate(-origin[0].toFloat(), -origin[1].toFloat())
        canvas.drawBitmap(shot, 0f, 0f, null)
        paint.clearShadowLayer()
        paint.style = Paint.Style.FILL
        paint.color = 0x55000000
        canvas.drawRect(0f, 0f, shot.width.toFloat(), shot.height.toFloat(), paint)
        if (!sel.isEmpty) {
            canvas.drawBitmap(shot, sel, sel, null)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = Color.GREEN
            canvas.drawRect(sel, paint)
        }
        paint.clearShadowLayer()
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        paint.textSize = 42f
        paint.setShadowLayer(8f, 0f, 0f, Color.BLACK)
        canvas.drawText("Drag a box around the target. Tap to cancel.", 40f, shot.height / 2f, paint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.rawX.toInt().coerceIn(0, shot.width)
        val y = e.rawY.toInt().coerceIn(0, shot.height)
        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                startX = x
                startY = y
                sel = Rect()
            }
            MotionEvent.ACTION_MOVE -> sel = Rect(minOf(x, startX), minOf(y, startY), maxOf(x, startX), maxOf(y, startY))
            MotionEvent.ACTION_UP -> done(sel.takeIf { it.width() >= 16 && it.height() >= 16 })
        }
        invalidate()
        return true
    }
}
