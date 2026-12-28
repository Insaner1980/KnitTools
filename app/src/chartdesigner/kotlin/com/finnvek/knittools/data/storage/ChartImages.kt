package com.finnvek.knittools.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import androidx.core.graphics.createBitmap
import com.finnvek.knittools.domain.calculator.ChartPixels
import com.finnvek.knittools.domain.calculator.Design
import com.finnvek.knittools.domain.calculator.Motif

internal fun decodeChartPhoto(context: Context, uri: Uri): ChartPixels {
    require(uri.scheme == "content")
    val image = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        val width = info.size.width
        val height = info.size.height
        require(width.toLong() * height in 1..100_000_000L && !info.isAnimated)
        val longEdge = maxOf(width, height)
        if (longEdge > 1600) {
            decoder.setTargetSize(maxOf(1, (width * 1600L / longEdge).toInt()), maxOf(1, (height * 1600L / longEdge).toInt()))
        }
        decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    try {
        val pixels = IntArray(image.width * image.height)
        image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        if (image.hasAlpha()) for (i in pixels.indices) {
            val p = pixels[i]
            val a = Color.alpha(p)
            fun overWhite(channel: Int) = (a * channel + (255 - a) * 255) / 255
            pixels[i] = Color.rgb(overWhite(Color.red(p)), overWhite(Color.green(p)), overWhite(Color.blue(p)))
        }
        return ChartPixels(image.width, image.height, pixels)
    } finally {
        image.recycle()
    }
}

internal fun lettering(text: String, size: Int, ground: Int, yarn: Int, spacing: Int = 0): Design? {
    if (text.isBlank() || text.length > 80 || size !in 8..64 || spacing !in 0..12) return null
    val paint = Paint().apply {
        typeface = Typeface.DEFAULT_BOLD
        textSize = size.toFloat()
        letterSpacing = spacing / textSize
        isAntiAlias = false
        color = Color.WHITE
    }
    if (text.codePoints().anyMatch { !Character.isWhitespace(it) && !paint.hasGlyph(String(Character.toChars(it))) }) return null
    val bounds = Rect()
    paint.getTextBounds(text, 0, text.length, bounds)
    val w = bounds.width()
    val h = bounds.height()
    if (w !in 1..300 || h !in 1..400) return null
    val bitmap = createBitmap(w, h)
    try {
        Canvas(bitmap).drawText(text, -bounds.left.toFloat(), -bounds.top.toFloat(), paint)
        val cells = CharArray(w * h) { i ->
            if (Color.alpha(bitmap.getPixel(i % w, h - 1 - i / w)) >= 128) 'B' else 'A'
        }
        if ('B' !in cells) return null
        return Design(cells.concatToString(), listOf(ground, yarn), Motif(w, h))
    } finally {
        bitmap.recycle()
    }
}
