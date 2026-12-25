package com.example.voicecontrol

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager

data class IndexedTarget(
    val index: Int,
    val label: String,
    val bounds: Rect
)

class OverlayBadgeManager(private val context: Context) {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlayView: BadgeOverlayView? = null
    private var targets: List<IndexedTarget> = emptyList()
    private val clearRunnable = Runnable { hide() }

    fun showTargets(newTargets: List<IndexedTarget>, autoHideMs: Long = 12_000L) {
        targets = newTargets
        mainHandler.removeCallbacks(clearRunnable)
        mainHandler.post {
            if (targets.isEmpty()) {
                hide()
                return@post
            }
            if (overlayView == null) {
                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply { gravity = Gravity.TOP or Gravity.START }
                val view = BadgeOverlayView(context)
                overlayView = view
                windowManager.addView(view, params)
            }
            overlayView?.updateTargets(targets)
            mainHandler.postDelayed(clearRunnable, autoHideMs)
        }
    }

    fun getTargetByIndex(index: Int): IndexedTarget? = targets.firstOrNull { it.index == index }

    fun findTargetByLabel(spokenLabel: String): IndexedTarget? {
        val q = spokenLabel.trim().lowercase()
        if (q.isEmpty()) return null
        return targets.firstOrNull { it.label.lowercase() == q }
            ?: targets.firstOrNull { it.label.lowercase().contains(q) }
    }

    fun hide() {
        mainHandler.removeCallbacks(clearRunnable)
        mainHandler.post {
            overlayView?.let { runCatching { windowManager.removeView(it) } }
            overlayView = null
            targets = emptyList()
        }
    }

    private class BadgeOverlayView(context: Context) : View(context) {
        private var items: List<IndexedTarget> = emptyList()
        private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.parseColor("#FFEB3B")
        }
        private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#D32F2F")
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 34f
            isFakeBoldText = true
        }

        fun updateTargets(newItems: List<IndexedTarget>) {
            items = newItems
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            for (item in items) {
                val r = item.bounds
                canvas.drawRect(r, boxPaint)
                val badgeText = item.index.toString()
                val textWidth = textPaint.measureText(badgeText)
                val pad = 10f
                val left = r.left.toFloat()
                val top = (r.top - 44f).coerceAtLeast(8f)
                canvas.drawRoundRect(left, top, left + textWidth + pad * 2, top + 42f, 12f, 12f, pillPaint)
                canvas.drawText(badgeText, left + pad, top + 32f, textPaint)
            }
        }
    }
}
