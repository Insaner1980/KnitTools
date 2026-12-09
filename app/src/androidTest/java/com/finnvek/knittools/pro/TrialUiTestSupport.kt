package com.finnvek.knittools.pro

import android.app.Instrumentation
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

internal fun Instrumentation.findForegroundAppRoot(): AccessibilityNodeInfo? {
    val automation = uiAutomation
    val appPackage = targetContext.packageName
    val activeRoot = automation.rootInActiveWindow
    val windows = automation.windows
    // Input focus can move before the accessibility active root is updated.
    val foreground = windows.firstOrNull { it.isFocused } ?: windows.firstOrNull { it.isActive }
    if (activeRoot != null &&
        activeRoot.packageName?.toString() == appPackage &&
        (foreground == null || foreground.id == activeRoot.windowId)
    ) {
        return activeRoot
    }

    return foreground
        ?.takeIf { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && (it.isFocused || activeRoot == null) }
        ?.root
        ?.takeIf { it.packageName?.toString() == appPackage }
}

internal fun Instrumentation.describeAccessibilityWindows(): String {
    val automation = uiAutomation
    val activePackage = automation.rootInActiveWindow?.packageName
    val foreground =
        automation.windows
            .filter { it.isFocused || it.isActive }
            .joinToString { "type=${it.type}, package=${it.root?.packageName}, focused=${it.isFocused}" }
    return "active root=$activePackage, foreground windows=[$foreground]"
}

internal fun Instrumentation.findTrialText(
    value: String,
    includeContentDescription: Boolean = false,
): AccessibilityNodeInfo? {
    val root = findForegroundAppRoot() ?: return null
    return findTrialText(root, value, includeContentDescription)
}

internal fun findTrialText(
    node: AccessibilityNodeInfo,
    value: String,
    includeContentDescription: Boolean,
): AccessibilityNodeInfo? {
    if (node.isVisibleToUser &&
        (node.text?.toString() == value || (includeContentDescription && node.contentDescription?.toString() == value))
    ) {
        return node
    }
    for (index in 0 until node.childCount) {
        node.getChild(index)?.let { child ->
            findTrialText(child, value, includeContentDescription)?.let { return it }
        }
    }
    return null
}

internal fun Instrumentation.clickTrialText(
    value: String,
    includeContentDescription: Boolean = false,
) {
    waitForTrialUi("Clickable text: $value", this::describeAccessibilityWindows) {
        var node = findTrialText(value, includeContentDescription) ?: return@waitForTrialUi false
        while (!node.isClickable) node = node.parent ?: return@waitForTrialUi false
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }
}

internal fun waitForTrialUi(
    message: String,
    describeFailure: (() -> String)? = null,
    condition: () -> Boolean,
) {
    val deadline = SystemClock.uptimeMillis() + 15_000
    while (!condition()) {
        check(SystemClock.uptimeMillis() < deadline) {
            describeFailure?.let { "$message (${it()})" } ?: message
        }
        SystemClock.sleep(50)
    }
}
