package com.finnvek.knittools.data.local

import com.finnvek.knittools.domain.calculator.ChartGauge
import com.finnvek.knittools.domain.calculator.Design
import com.finnvek.knittools.domain.calculator.Motif
import com.finnvek.knittools.domain.calculator.InkLayer
import com.finnvek.knittools.domain.calculator.CustomStitch
import com.finnvek.knittools.domain.calculator.symbols
import com.finnvek.knittools.domain.calculator.stack
import com.finnvek.knittools.domain.calculator.commands
import com.finnvek.knittools.domain.calculator.validCatches
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest

internal data class NamedChart(val name: String, val design: Design) {
    init { require(name.isNotBlank() && name == name.trim() && validLabel(name)) }
}

private fun validLabel(value: String) = value.length <= 80 && value.none { it.isISOControl() } &&
    value.toByteArray().decodeToString() == value

internal object ChartCodec {
    private const val VERSION = 3
    private const val MAX_BYTES = 1000000
    private const val MAGIC = 0x4b544c31 // KTL1
    private const val MAX_ARCHIVE = 64 * 1024 * 1024

    private fun validate(d: Design) {
        require(d.ids.length in 2..16 && d.ids.first() == 'A' && d.ids.all { it in 'A'..'P' })
        require(d.ids.toSet().size == d.ids.length && d.palette.size == d.ids.length)
        require(d.palette.distinct().size == d.palette.size && d.palette.all { it ushr 24 == 255 })
        require(d.labels.size == d.ids.length && d.labels.all(::validLabel))
        require(d.cells.length == d.motif.width * d.motif.height && d.cells.all { it in d.ids })
        require(d.available == null || d.available in 1..1000000)
        require(d.layers.size <= 6 && d.layers.all { validLabel(it.name) && it.cells.all { id -> id in d.ids } })
        if (d.layers.isEmpty()) require(d.activeLayer == 0)
        else require(d == d.stack(d.layers, d.activeLayer))
        require(d.catches.size <= 4096 && d.validCatches() == d)
        require(d.glossary.size <= 8 && d.glossary.all { validLabel(it.label) && validLabel(it.explanation) })
        require(d.symbols.distinctBy { it.glyph }.size == d.symbols.size)
        require(d.symbols.distinctBy { it.label }.size == d.symbols.size)
        if (d.stitches.isNotEmpty()) {
            require(d.stitches.length == d.cells.length)
            for (row in 1..d.motif.height) d.commands(row)
        }
        require(d.gauge.ratio?.let { it in .1..10.0 } != false)
    }

    fun encode(d: Design): ByteArray {
        validate(d)
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { out ->
            val extended = d.layers.isNotEmpty() || d.catches.isNotEmpty() || d.stitches.isNotEmpty()
            out.writeByte(if (d.glossary.isNotEmpty()) VERSION else if (extended) 2 else 1)
            out.writeShort(d.motif.width)
            out.writeShort(d.motif.height)
            out.writeBoolean(d.flat)
            out.writeBoolean(d.fromLeft)
            out.writeBoolean(d.gauge.inches)
            out.writeDouble(d.gauge.stitchesPerMm ?: 0.0)
            out.writeDouble(d.gauge.rowsPerMm ?: 0.0)
            out.writeInt(d.available ?: 0)
            out.writeByte(d.ids.length)
            d.ids.forEachIndexed { index, c ->
                out.writeByte(c.code)
                out.writeInt(d.palette[index])
                out.writeUTF(d.labels[index])
            }
            out.writeBytes(d.cells)
            if (extended || d.glossary.isNotEmpty()) {
                out.writeByte(d.layers.size)
                out.writeByte(d.activeLayer)
                for (layer in d.layers) {
                    out.writeUTF(layer.name)
                    out.writeBoolean(layer.visible)
                    out.writeBoolean(layer.locked)
                    out.writeBytes(layer.cells)
                }
                out.writeBoolean(d.stitches.isNotEmpty())
                out.writeBytes(d.stitches)
                if (d.glossary.isNotEmpty()) {
                    out.writeByte(d.glossary.size)
                    for (entry in d.glossary) {
                        out.writeByte(entry.glyph.code)
                        out.writeUTF(entry.label)
                        out.writeByte(entry.uses)
                        out.writeByte(entry.makes)
                        out.writeByte(entry.span)
                        out.writeUTF(entry.explanation)
                    }
                }
                out.writeShort(d.catches.size)
                d.catches.toSortedMap().forEach { (i, yarn) -> out.writeInt(i); out.writeByte(yarn.code) }
            }
        }
        return buffer.toByteArray().also { require(it.size <= MAX_BYTES) }
    }

    fun decode(bytes: ByteArray): Design {
        require(bytes.size in 1..MAX_BYTES)
        val input = DataInputStream(bytes.inputStream())
        fun flag() = input.readUnsignedByte().also { require(it <= 1) } == 1
        val version = input.readUnsignedByte()
        require(version in 1..VERSION)
        val size = Motif(input.readUnsignedShort(), input.readUnsignedShort())
        val flat = flag()
        val left = flag()
        val inches = flag()
        fun density() = input.readDouble().takeUnless { it == 0.0 }
        val gauge = ChartGauge(density(), density(), inches)
        val available = input.readInt().takeUnless { it == 0 }
        val count = input.readUnsignedByte()
        require(count in 2..16)
        val palette = mutableListOf<Int>()
        val labels = mutableListOf<String>()
        val ids = buildString {
            repeat(count) {
                append(input.readUnsignedByte().toChar())
                palette.add(input.readInt())
                labels.add(input.readUTF())
            }
        }
        fun grid(): String = ByteArray(size.width * size.height).also { input.readFully(it) }.decodeToString(throwOnInvalidSequence = true)
        val plain = Design(grid(), palette, size, ids, labels, flat, left, gauge, available)
        val result = if (version == 1) plain else {
            val depth = input.readUnsignedByte().also { require(it <= 6) }
            val active = input.readUnsignedByte()
            val sheets = List(depth) {
                val name = input.readUTF()
                val visible = flag()
                val locked = flag()
                InkLayer(name, grid(), visible, locked)
            }
            val stitches = if (flag()) grid() else ""
            val glossary = if (version < 3) emptyList() else List(input.readUnsignedByte().also { require(it in 1..8) }) {
                CustomStitch(input.readUnsignedByte().toChar(), input.readUTF(), input.readUnsignedByte(),
                    input.readUnsignedByte(), input.readUnsignedByte(), input.readUTF())
            }
            val catches = buildMap {
                repeat(input.readUnsignedShort().also { require(it <= 4096) }) {
                    require(put(input.readInt(), input.readUnsignedByte().toChar()) == null)
                }
            }
            plain.copy(layers = sheets, activeLayer = active, stitches = stitches, catches = catches, glossary = glossary)
        }
        require(input.available() == 0)
        return result.also(::validate)
    }

    // Stream one record at a time. The caller wraps all restored inserts in a single transaction.
    suspend fun backup(stream: OutputStream, count: Int, get: suspend (Int) -> NamedChart) {
        require(count in 1..10000)
        val hash = MessageDigest.getInstance("SHA-256")
        val out = DataOutputStream(DigestOutputStream(stream, hash))
        out.writeInt(MAGIC)
        out.writeInt(count)
        repeat(count) {
            val item = get(it)
            val payload = encode(item.design)
            out.writeUTF(item.name)
            out.writeInt(payload.size)
            out.write(payload)
            require(out.size() <= MAX_ARCHIVE)
        }
        stream.write(hash.digest())
        stream.flush()
    }

    suspend fun restore(stream: InputStream, insert: suspend (NamedChart) -> Unit): Int {
        val hash = MessageDigest.getInstance("SHA-256")
        val input = DataInputStream(DigestInputStream(stream, hash))
        require(input.readInt() == MAGIC)
        val count = input.readInt()
        require(count in 1..10000)
        var used = 8
        repeat(count) {
            val name = input.readUTF()
            val length = input.readInt()
            require(length in 1..MAX_BYTES)
            used += 6 + name.toByteArray().size + length
            require(used <= MAX_ARCHIVE)
            val bytes = ByteArray(length)
            input.readFully(bytes)
            insert(NamedChart(name, decode(bytes)))
        }
        val actual = hash.digest()
        val expected = ByteArray(32)
        DataInputStream(stream).readFully(expected)
        require(MessageDigest.isEqual(actual, expected) && stream.read() == -1)
        return count
    }
}
