package com.finnvek.knittools.data.storage

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import com.finnvek.knittools.domain.calculator.Design
import java.io.File
import kotlin.math.*

internal enum class ChartMedia { Fabric, Pair, Movie }

// Precompute the colour and knitting order once per pixel. The background is
// independent of the source photo, project, chart title and yarn names.
private class Swatch(val design: Design, val width: Int, val height: Int, val active: () -> Unit) {
    val paper = 0xfff7f5ef.toInt()
    val rgb = IntArray(width * height) { paper }
    val order = IntArray(rgb.size)
    private val w = design.motif.width
    private val h = design.motif.height

    fun panel(left: Int, right: Int, knitted: Boolean) {
        val aspect = if (knitted) design.gauge.ratio ?: .75 else 1.0
        val pitch = minOf((right - left - 24.0) / w, (height - 24.0) / (h * aspect))
        val rise = pitch * aspect
        val x0 = (left + right - pitch * w) / 2
        val y0 = (height - rise * h) / 2
        for (y in 0 until height) {
            active()
            val v = (y + .5 - y0) / rise
            if (v < 0 || v >= h) continue
            val row = h - v.toInt()
            for (x in left until right) {
                val u = (x + .5 - x0) / pitch
                if (u < 0 || u >= w) continue
                val c = u.toInt()
                val cell = (row - 1) * w + c
                if (design.stitches.getOrNull(cell) == '-') continue
                val i = y * width + x
                order[i] = (row - 1) * w + (if (design.startsLeft(row)) c + 1 else w - c)
                val shade = design.palette[design.ids.indexOf(design.cells[cell])]
                val dx = u - c
                val dy = v - floor(v)
                val light = when {
                    min(pitch, rise) < 3.0 -> 1.0
                    !knitted -> if (dx * pitch < 1 || dy * rise < 1) .72 else 1.0
                    else -> {
                        val leg = abs(abs(dx - .5) - .41 + .31 * dy)
                        .69 + .39 * exp(-leg * leg * 44) + .025 * sin(17 * u + 27 * v)
                    }
                }
                fun channel(shift: Int) = ((shade shr shift and 255) * light).roundToInt().coerceIn(0,255)
                rgb[i] = 0xff000000.toInt() or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
            }
        }
    }
}

internal fun renderMedia(design: Design, kind: ChartMedia, file: File, active: () -> Unit) {
    if (kind == ChartMedia.Movie) {
        val swatch = Swatch(design, 432, 768, active)
        swatch.panel(0, swatch.width, true)
        encodeMovie(swatch, file)
        return
    }
    val paired = kind == ChartMedia.Pair
    val swatch = Swatch(design, if (paired) 2400 else 1440, 1440, active)
    val split = if (paired) swatch.width / 2 else 0
    if (paired) swatch.panel(0, split, false)
    swatch.panel(split, swatch.width, true)
    val image = Bitmap.createBitmap(swatch.rgb, swatch.width, swatch.height, Bitmap.Config.ARGB_8888)
    try {
        active()
        file.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    } finally { image.recycle() }
}

private fun encodeMovie(s: Swatch, file: File) {
    val mime = MediaFormat.MIMETYPE_VIDEO_AVC
    val format = MediaFormat.createVideoFormat(mime, s.width, s.height).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        setInteger(MediaFormat.KEY_BIT_RATE, 2_000_000)
        setInteger(MediaFormat.KEY_FRAME_RATE, 15)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
    }
    // Byte-buffer export on the Pixel hardware encoder stopped returning input slots
    // mid-clip. Prefer a software encoder for these small, offline YUV frames.
    val software = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull {
        it.isEncoder && it.isSoftwareOnly && mime in it.supportedTypes &&
            it.getCapabilitiesForType(mime).isFormatSupported(format)
    }
    val codec = if (software == null) MediaCodec.createEncoderByType(mime)
        else MediaCodec.createByCodecName(software.name)
    try {
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val info = MediaCodec.BufferInfo()
            var track = -1
            var frame = 0
            var idle = 0
            val steps = min(150, s.design.cells.length)
            val total = steps + 16
            while (true) {
                s.active()
                check(++idle < 500) { "Video encoder stopped responding at frame $frame" }
                val input = if (frame <= total) codec.dequeueInputBuffer(10_000) else -1
                if (input >= 0) {
                    val time = frame * 1_000_000L / 15
                    if (frame == total) codec.queueInputBuffer(input, 0, 0, time, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    else {
                        val image = checkNotNull(codec.getInputImage(input))
                        val shown = min(frame, steps) * s.design.cells.length / steps
                        for ((p, plane) in image.planes.withIndex()) {
                            val stride = if (p == 0) 1 else 2
                            val buffer = plane.buffer
                            val base = buffer.position()
                            for (y in 0 until s.height step stride) {
                                val row = base + y / stride * plane.rowStride
                                for (x in 0 until s.width step stride) {
                                    val i = y * s.width + x
                                    val argb = if (s.order[i] <= shown) s.rgb[i] else s.paper
                                    val r = argb shr 16 and 255
                                    val g = argb shr 8 and 255
                                    val b = argb and 255
                                    val value = when (p) {
                                        0 -> ((66*r + 129*g + 25*b + 128) shr 8) + 16
                                        1 -> ((-38*r - 74*g + 112*b + 128) shr 8) + 128
                                        else -> ((112*r - 94*g - 18*b + 128) shr 8) + 128
                                    }
                                    buffer.put(row + x / stride * plane.pixelStride, value.toByte())
                                }
                            }
                        }
                        codec.queueInputBuffer(input, 0, s.width * s.height * 3 / 2, time, 0)
                    }
                    frame++
                    idle = 0
                }
                val index = codec.dequeueOutputBuffer(info, 10_000)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                } else if (index >= 0) {
                    idle = 0
                    try {
                        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0)
                            muxer.writeSampleData(track, checkNotNull(codec.getOutputBuffer(index)), info)
                    } finally { codec.releaseOutputBuffer(index, false) }
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            muxer.stop()
        } finally { muxer.release() }
    } finally { codec.release() }
}
