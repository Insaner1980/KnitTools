package com.finnvek.knittools.ui

import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat

internal val AccessibilityNodeInfo.isCheckedCompat: Boolean
    get() = AccessibilityNodeInfoCompat.wrap(this).checked == AccessibilityNodeInfoCompat.CHECKED_STATE_TRUE

internal fun descendants(view: View): List<View> =
    listOf(view) +
        if (view is ViewGroup) {
            (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) }
        } else {
            emptyList()
        }
