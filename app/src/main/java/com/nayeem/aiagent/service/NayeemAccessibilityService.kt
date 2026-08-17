package com.nayeem.aiagent.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.nayeem.aiagent.model.ActionType
import com.nayeem.aiagent.model.AgentAction
import com.nayeem.aiagent.model.ExecutionResult
import com.nayeem.aiagent.util.InstalledAppsHelper
import kotlinx.coroutines.delay

/**
 * The engine that turns a validated AgentAction into a real on-screen action,
 * using AccessibilityNodeInfo tree traversal (for finding elements by text /
 * content-description / resource-id) and dispatchGesture (for click / scroll /
 * long-press coordinates).
 *
 * Kept deliberately simple for v1: no screen-reading/vision, no autonomous
 * looping - it strictly executes the fixed list of actions handed to it.
 */
class NayeemAccessibilityService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // No continuous listening/logic needed for v1 - actions are executed
        // on-demand via executeAction(), not reactively from events.
    }

    override fun onInterrupt() {}

    /**
     * Executes a single action. Suspends briefly where needed (e.g. after
     * OPEN_APP, to give the target app time to render) so the next action
     * in the plan has a better chance of finding its UI element.
     */
    suspend fun executeAction(action: AgentAction): ExecutionResult {
        return try {
            when (action.type) {
                ActionType.OPEN_APP -> openApp(action)
                ActionType.CLICK -> clickByTarget(action.target)
                ActionType.TYPE -> typeText(action.text)
                ActionType.PRESS_ENTER -> pressEnter()
                ActionType.BACK -> {
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    ExecutionResult(action, true, "Back করা হয়েছে")
                }
                ActionType.HOME -> {
                    performGlobalAction(GLOBAL_ACTION_HOME)
                    ExecutionResult(action, true, "Home এ যাওয়া হয়েছে")
                }
                ActionType.RECENT_APPS -> {
                    performGlobalAction(GLOBAL_ACTION_RECENTS)
                    ExecutionResult(action, true, "Recent apps খোলা হয়েছে")
                }
                ActionType.SCROLL_UP -> scroll(up = true)
                ActionType.SCROLL_DOWN -> scroll(up = false)
                ActionType.LONG_PRESS -> longPressByTarget(action.target)
                ActionType.WAIT -> {
                    delay(action.waitMs ?: 500)
                    ExecutionResult(action, true, "অপেক্ষা সম্পন্ন")
                }
            }
        } catch (e: Exception) {
            ExecutionResult(action, false, "ত্রুটি: ${e.message}")
        }
    }

    private suspend fun openApp(action: AgentAction): ExecutionResult {
        val pkg = InstalledAppsHelper.resolvePackage(this, action.appLabel, action.packageName)
            ?: return ExecutionResult(action, false, "অ্যাপটি খুঁজে পাওয়া যায়নি: ${action.appLabel ?: action.packageName}")

        val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
            ?: return ExecutionResult(action, false, "অ্যাপ লঞ্চ করা যায়নি: $pkg")

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(launchIntent)
        delay(1200) // let the app open and render before the next action runs
        return ExecutionResult(action, true, "$pkg খোলা হয়েছে")
    }

    private fun clickByTarget(target: String?): ExecutionResult {
        val action = AgentAction(ActionType.CLICK, target = target)
        if (target.isNullOrBlank()) return ExecutionResult(action, false, "কোনো target দেওয়া হয়নি")
        val node = findNodeByText(target) ?: return ExecutionResult(action, false, "উপাদান খুঁজে পাওয়া যায়নি: $target")

        val clickable = findClickableAncestorOrSelf(node)
        val performed = clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
        if (performed) return ExecutionResult(action, true, "ক্লিক করা হয়েছে: $target")

        // fallback: gesture tap at node's screen bounds center
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        return if (tapAt(bounds.centerX().toFloat(), bounds.centerY().toFloat())) {
            ExecutionResult(action, true, "ট্যাপ করা হয়েছে: $target")
        } else {
            ExecutionResult(action, false, "ক্লিক ব্যর্থ হয়েছে: $target")
        }
    }

    private fun longPressByTarget(target: String?): ExecutionResult {
        val action = AgentAction(ActionType.LONG_PRESS, target = target)
        if (target.isNullOrBlank()) return ExecutionResult(action, false, "কোনো target দেওয়া হয়নি")
        val node = findNodeByText(target) ?: return ExecutionResult(action, false, "উপাদান খুঁজে পাওয়া যায়নি: $target")
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        return if (longPressAt(bounds.centerX().toFloat(), bounds.centerY().toFloat())) {
            ExecutionResult(action, true, "Long press করা হয়েছে: $target")
        } else {
            ExecutionResult(action, false, "Long press ব্যর্থ হয়েছে: $target")
        }
    }

    private fun typeText(text: String?): ExecutionResult {
        val action = AgentAction(ActionType.TYPE, text = text)
        if (text.isNullOrBlank()) return ExecutionResult(action, false, "টাইপ করার টেক্সট দেওয়া হয়নি")

        val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: findFirstEditableNode(rootInActiveWindow)
            ?: return ExecutionResult(action, false, "কোনো টেক্সট ইনপুট ফিল্ড পাওয়া যায়নি")

        val arguments = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
        return if (ok) ExecutionResult(action, true, "টাইপ করা হয়েছে: $text")
        else ExecutionResult(action, false, "টাইপ করা ব্যর্থ হয়েছে")
    }

    private fun pressEnter(): ExecutionResult {
        val action = AgentAction(ActionType.PRESS_ENTER)
        val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        val performed = focused?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id) ?: false
        return if (performed) ExecutionResult(action, true, "Enter চাপা হয়েছে")
        else ExecutionResult(action, false, "Enter চাপা ব্যর্থ হয়েছে (কীবোর্ড সাপোর্ট নাও করতে পারে)")
    }

    private suspend fun scroll(up: Boolean): ExecutionResult {
        val actionType = if (up) ActionType.SCROLL_UP else ActionType.SCROLL_DOWN
        val action = AgentAction(actionType)
        val metrics = resources.displayMetrics
        val centerX = metrics.widthPixels / 2f
        val startY = if (up) metrics.heightPixels * 0.35f else metrics.heightPixels * 0.65f
        val endY = if (up) metrics.heightPixels * 0.65f else metrics.heightPixels * 0.35f

        val path = Path().apply { moveTo(centerX, startY); lineTo(centerX, endY) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 300))
            .build()

        val success = dispatchGestureSuspend(gesture)
        return ExecutionResult(action, success, if (success) "স্ক্রল করা হয়েছে" else "স্ক্রল ব্যর্থ হয়েছে")
    }

    private fun tapAt(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 80))
            .build()
        return dispatchGestureSync(gesture)
    }

    private fun longPressAt(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 700))
            .build()
        return dispatchGestureSync(gesture)
    }

    // --- Gesture dispatch helpers (synchronous-style wrappers around the callback API) ---

    private fun dispatchGestureSync(gesture: GestureDescription): Boolean {
        var result = false
        val latch = java.util.concurrent.CountDownLatch(1)
        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                result = true; latch.countDown()
            }
            override fun onCancelled(gestureDescription: GestureDescription?) {
                result = false; latch.countDown()
            }
        }, Handler(Looper.getMainLooper()))
        latch.await(3, java.util.concurrent.TimeUnit.SECONDS)
        return result
    }

    private suspend fun dispatchGestureSuspend(gesture: GestureDescription): Boolean =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resumeWith(Result.success(true))
                }
                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resumeWith(Result.success(false))
                }
            }, Handler(Looper.getMainLooper()))
        }

    // --- Node lookup helpers ---

    private fun findNodeByText(target: String): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        // Try exact/contains match on text, content-description, and view-id text.
        findNodeRecursive(root) { node ->
            val text = node.text?.toString()
            val desc = node.contentDescription?.toString()
            (text != null && text.contains(target, ignoreCase = true)) ||
                (desc != null && desc.contains(target, ignoreCase = true))
        }?.let { return it }
        return null
    }

    private fun findFirstEditableNode(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (root == null) return null
        return findNodeRecursive(root) { it.isEditable }
    }

    private fun findNodeRecursive(
        node: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? {
        if (predicate(node)) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeRecursive(child, predicate)
            if (found != null) return found
        }
        return null
    }

    private fun findClickableAncestorOrSelf(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 8) {
            if (current.isClickable) return current
            current = current.parent
            depth++
        }
        return null
    }

    companion object {
        /** Simple static reference so the UI layer can check "is the service running/bound". */
        @Volatile var instance: NayeemAccessibilityService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }
}
