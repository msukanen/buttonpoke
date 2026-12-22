package net.msukanen.buttonpoke

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/** Shows a frozen screenshot; drag a rectangle and use offset handles to fine-tune even tiny regions. */
@SuppressLint("ViewConstructor")
class SelectionView(
    context: Context,
    private val shot: Bitmap,
    private val done: (Rect?) -> Unit,
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val origin = IntArray(2)

    private enum class Mode { DRAWING, EDITING }
    private var mode = Mode.DRAWING

    private var startX = 0
    private var startY = 0
    private var sel = Rect(0, 0, 0, 0)

    private enum class Handle { NONE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, INSIDE }
    private var activeHandle = Handle.NONE
    private var touchOffsetX = 0
    private var touchOffsetY = 0

    private val acceptButtonRect = RectF()
    private val cancelButtonRect = RectF()

    private val handleOffset = 50f // Offset distance outward so handles never clump for small selections

    override fun onDraw(canvas: Canvas) {
        getLocationOnScreen(origin)
        canvas.translate(-origin[0].toFloat(), -origin[1].toFloat())
        canvas.drawBitmap(shot, 0f, 0f, null)

        // Dim background
        paint.style = Paint.Style.FILL
        paint.color = 0x55000000
        canvas.drawRect(0f, 0f, shot.width.toFloat(), shot.height.toFloat(), paint)

        if (!sel.isEmpty) {
            // Draw clear preview inside selection
            canvas.drawBitmap(shot, sel, sel, null)

            // Draw border
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = Color.GREEN
            canvas.drawRect(sel.left.toFloat(), sel.top.toFloat(), sel.right.toFloat(), sel.bottom.toFloat(), paint)

            if (mode == Mode.EDITING) {
                // Compute offset handle positions
                val tlX = sel.left - handleOffset
                val tlY = sel.top - handleOffset
                val trX = sel.right + handleOffset
                val trY = sel.top - handleOffset
                val blX = sel.left - handleOffset
                val blY = sel.bottom + handleOffset
                val brX = sel.right + handleOffset
                val brY = sel.bottom + handleOffset

                // Draw connector lines from box corners to offset handles
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2f
                paint.color = Color.argb(180, 255, 255, 255)
                canvas.drawLine(sel.left.toFloat(), sel.top.toFloat(), tlX, tlY, paint)
                canvas.drawLine(sel.right.toFloat(), sel.top.toFloat(), trX, trY, paint)
                canvas.drawLine(sel.left.toFloat(), sel.bottom.toFloat(), blX, blY, paint)
                canvas.drawLine(sel.right.toFloat(), sel.bottom.toFloat(), brX, brY, paint)

                // Draw 4 corner handles
                paint.style = Paint.Style.FILL
                val handleRadius = 24f
                val handles = listOf(tlX to tlY, trX to trY, blX to blY, brX to brY)
                for ((hx, hy) in handles) {
                    paint.color = Color.WHITE
                    canvas.drawCircle(hx, hy, handleRadius, paint)
                    paint.style = Paint.Style.STROKE
                    paint.color = Color.GREEN
                    paint.strokeWidth = 4f
                    canvas.drawCircle(hx, hy, handleRadius, paint)
                    paint.style = Paint.Style.FILL
                }

                // Draw Accept and Cancel buttons below selection or bottom of screen
                val btnW = 240f
                val btnH = 90f
                val spacing = 40f
                val centerX = (sel.left + sel.right) / 2f
                val btnY = (sel.bottom + maxOf(60f, handleOffset + 20f)).coerceAtMost(shot.height - btnH - 40f)

                cancelButtonRect.set(centerX - btnW - spacing / 2f, btnY, centerX - spacing / 2f, btnY + btnH)
                acceptButtonRect.set(centerX + spacing / 2f, btnY, centerX + btnW + spacing / 2f, btnY + btnH)

                // Cancel button
                paint.style = Paint.Style.FILL
                paint.color = Color.argb(220, 180, 50, 50)
                canvas.drawRoundRect(cancelButtonRect, 16f, 16f, paint)
                paint.color = Color.WHITE
                paint.textSize = 36f
                canvas.drawText("✕ Cancel", cancelButtonRect.left + 35f, cancelButtonRect.top + 60f, paint)

                // Accept button
                paint.style = Paint.Style.FILL
                paint.color = Color.argb(220, 40, 160, 60)
                canvas.drawRoundRect(acceptButtonRect, 16f, 16f, paint)
                paint.color = Color.WHITE
                canvas.drawText("✓ Accept", acceptButtonRect.left + 35f, acceptButtonRect.top + 60f, paint)
            }
        }

        // Instruction text
        paint.clearShadowLayer()
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        paint.textSize = 38f
        paint.setShadowLayer(8f, 0f, 0f, Color.BLACK)
        val instruction = if (mode == Mode.DRAWING) {
            "Drag a box around the target."
        } else {
            "Fine-tune with offset handles, then Accept or Cancel."
        }
        canvas.drawText(instruction, 40f, 80f, paint)
        paint.clearShadowLayer()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.rawX.toInt().coerceIn(0, shot.width)
        val y = e.rawY.toInt().coerceIn(0, shot.height)

        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                if (mode == Mode.EDITING) {
                    if (acceptButtonRect.contains(e.rawX, e.rawY)) {
                        done(sel.takeIf { it.width() >= 10 && it.height() >= 10 })
                        return true
                    }
                    if (cancelButtonRect.contains(e.rawX, e.rawY)) {
                        done(null)
                        return true
                    }

                    // Offset handle centers
                    val tlX = (sel.left - handleOffset).toInt()
                    val tlY = (sel.top - handleOffset).toInt()
                    val trX = (sel.right + handleOffset).toInt()
                    val trY = (sel.top - handleOffset).toInt()
                    val blX = (sel.left - handleOffset).toInt()
                    val blY = (sel.bottom + handleOffset).toInt()
                    val brX = (sel.right + handleOffset).toInt()
                    val brY = (sel.bottom + handleOffset).toInt()

                    val hr = 60 // Generous touch radius for handles
                    when {
                        abs(x - tlX) < hr && abs(y - tlY) < hr -> activeHandle = Handle.TOP_LEFT
                        abs(x - trX) < hr && abs(y - trY) < hr -> activeHandle = Handle.TOP_RIGHT
                        abs(x - blX) < hr && abs(y - blY) < hr -> activeHandle = Handle.BOTTOM_LEFT
                        abs(x - brX) < hr && abs(y - brY) < hr -> activeHandle = Handle.BOTTOM_RIGHT
                        sel.contains(x, y) -> {
                            activeHandle = Handle.INSIDE
                            touchOffsetX = x - sel.left
                            touchOffsetY = y - sel.top
                        }
                        else -> {
                            // Tap outside: start new drawing
                            mode = Mode.DRAWING
                            startX = x
                            startY = y
                            sel = Rect(x, y, x, y)
                            activeHandle = Handle.NONE
                        }
                    }
                } else {
                    startX = x
                    startY = y
                    sel = Rect(x, y, x, y)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (mode == Mode.EDITING) {
                    when (activeHandle) {
                        Handle.TOP_LEFT -> {
                            val newLeft = (x + handleOffset).toInt().coerceAtMost(sel.right - 10)
                            val newTop = (y + handleOffset).toInt().coerceAtMost(sel.bottom - 10)
                            sel.set(newLeft, newTop, sel.right, sel.bottom)
                        }
                        Handle.TOP_RIGHT -> {
                            val newRight = (x - handleOffset).toInt().coerceAtLeast(sel.left + 10)
                            val newTop = (y + handleOffset).toInt().coerceAtMost(sel.bottom - 10)
                            sel.set(sel.left, newTop, newRight, sel.bottom)
                        }
                        Handle.BOTTOM_LEFT -> {
                            val newLeft = (x + handleOffset).toInt().coerceAtMost(sel.right - 10)
                            val newBottom = (y - handleOffset).toInt().coerceAtLeast(sel.top + 10)
                            sel.set(newLeft, sel.top, sel.right, newBottom)
                        }
                        Handle.BOTTOM_RIGHT -> {
                            val newRight = (x - handleOffset).toInt().coerceAtLeast(sel.left + 10)
                            val newBottom = (y - handleOffset).toInt().coerceAtLeast(sel.top + 10)
                            sel.set(sel.left, sel.top, newRight, newBottom)
                        }
                        Handle.INSIDE -> {
                            val w = sel.width()
                            val h = sel.height()
                            val newLeft = (x - touchOffsetX).coerceIn(0, shot.width - w)
                            val newTop = (y - touchOffsetY).coerceIn(0, shot.height - h)
                            sel.set(newLeft, newTop, newLeft + w, newTop + h)
                        }
                        Handle.NONE -> {}
                    }
                } else {
                    sel = Rect(minOf(x, startX), minOf(y, startY), maxOf(x, startX), maxOf(y, startY))
                }
            }
            MotionEvent.ACTION_UP -> {
                if (mode == Mode.DRAWING) {
                    if (sel.width() >= 10 && sel.height() >= 10) {
                        mode = Mode.EDITING
                    } else {
                        sel = Rect()
                    }
                }
                activeHandle = Handle.NONE
            }
        }
        invalidate()
        return true
    }
}
