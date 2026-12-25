package com.example.voicecontrol

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.util.DisplayMetrics
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class PhoneAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: PhoneAccessibilityService? = null
    }

    private lateinit var overlayManager: OverlayBadgeManager

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        overlayManager = OverlayBadgeManager(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (::overlayManager.isInitialized) overlayManager.hide()
        instance = null
        super.onDestroy()
    }

    fun performBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun performHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun performRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)

    fun scrollVertical(down: Boolean): Boolean {
        val metrics: DisplayMetrics = resources.displayMetrics
        val centerX = metrics.widthPixels * 0.5f
        val startY = metrics.heightPixels * (if (down) 0.75f else 0.25f)
        val endY = metrics.heightPixels * (if (down) 0.25f else 0.75f)
        val path = Path().apply {
            moveTo(centerX, startY)
            lineTo(centerX, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 300))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun showNumberedOverlays(): Int {
        val root = rootInActiveWindow ?: return 0
        val collected = mutableListOf<IndexedTarget>()
        collectClickableNodes(root, collected)
        val capped = collected.take(40)
        overlayManager.showTargets(capped)
        return capped.size
    }

    fun hideOverlays() {
        if (::overlayManager.isInitialized) overlayManager.hide()
    }

    fun tapNumber(index: Int): Boolean {
        val target = overlayManager.getTargetByIndex(index) ?: return false
        val ok = tapBounds(target.bounds)
        overlayManager.hide()
        return ok
    }

    fun tapByName(label: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val query = label.trim().lowercase()
        if (query.isEmpty()) return false
        val collected = mutableListOf<IndexedTarget>()
        collectClickableNodes(root, collected)
        val match = collected.firstOrNull { it.label.lowercase() == query }
            ?: collected.firstOrNull { it.label.lowercase().contains(query) }
            ?: overlayManager.findTargetByLabel(query)
            ?: return false
        val ok = tapBounds(match.bounds)
        overlayManager.hide()
        return ok
    }

    private fun tapBounds(rect: Rect): Boolean {
        val path = Path().apply { moveTo(rect.exactCenterX(), rect.exactCenterY()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 80))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    private fun collectClickableNodes(node: AccessibilityNodeInfo, out: MutableList<IndexedTarget>) {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        val text = (node.text ?: node.contentDescription)?.toString()?.trim().orEmpty()
        val isVisible = !rect.isEmpty && rect.width() > 12 && rect.height() > 12
        if (isVisible && (node.isClickable || node.isCheckable)) {
            out.add(IndexedTarget(out.size + 1, text, Rect(rect)))
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectClickableNodes(child, out)
            child.recycle()
        }
    }

    fun openAppByName(spokenName: String): Boolean {
        val query = spokenName.trim().lowercase()
        if (query.isEmpty()) return false
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = packageManager.queryIntentActivities(intent, 0)
        val match = resolveInfos.firstOrNull { info ->
            val label = info.loadLabel(packageManager).toString().lowercase()
            label == query || label.contains(query) || query.contains(label)
        } ?: return false
        val launchIntent = packageManager.getLaunchIntentForPackage(match.activityInfo.packageName) ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(launchIntent)
        return true
    }
}
