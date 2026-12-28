package com.finnvek.knittools.domain.calculator

internal fun Design.extract(area: Region): Design {
    require(area.inside(motif))
    return remap(Motif(area.width, area.height)) { x, y ->
        (area.y + y) * motif.width + area.x + x
    }.copy(available = null, fromLeft = startsLeft(area.y + 1))
}

// Match shades, not slot letters. An existing shade retains the destination yarn details.
internal fun Design.place(source: Design, x: Int, y: Int, transparent: Boolean): EditResult? {
    require(Region(x, y, source.motif.width, source.motif.height).inside(motif))
    val colours = palette.toMutableList()
    val names = labels.toMutableList()
    val references = yarns.toMutableMap()
    var letters = ids
    val map = mutableMapOf<Char, Char>()
    for ((index, id) in source.ids.withIndex()) {
        if (id !in source.cells || (transparent && id == 'A')) continue
        val colour = source.palette[index]
        val existing = colours.indexOf(colour)
        if (existing >= 0) {
            map[id] = letters[existing]
        } else {
            val fresh = ('B'..'P').firstOrNull { it !in letters } ?: return null
            letters += fresh
            colours.add(colour)
            names.add(source.labels[index])
            source.yarns[id]?.let { references[fresh] = it }
            map[id] = fresh
        }
    }
    if (!writable) return null
    val result = ink.toCharArray()
    var lost = 0
    source.cells.forEachIndexed { i, id ->
        val mapped = map[id] ?: return@forEachIndexed
        val position = (y + i / source.motif.width) * motif.width + x + i % source.motif.width
        if (result[position] != 'A' && result[position] != mapped) lost++
        result[position] = mapped
    }
    val merged = copy(palette = colours, labels = names, ids = letters, yarns = references)
    return EditResult(merged.paintInk(result.concatToString()), lost)
}
