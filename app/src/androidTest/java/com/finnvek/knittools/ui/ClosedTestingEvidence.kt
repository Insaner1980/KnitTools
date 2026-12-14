package com.finnvek.knittools.ui

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

internal fun captureClosedTestingEvidence(name: String) {
    if (InstrumentationRegistry.getArguments().getString("closedTestingEvidence") != "true") return
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val directory =
        File(requireNotNull(instrumentation.targetContext.getExternalFilesDir(null)), "closed-testing-evidence")
    directory.mkdirs()
    SystemClock.sleep(350)
    val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
    try {
        File(directory, "$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    } finally {
        bitmap.recycle()
    }
}
