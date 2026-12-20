package com.finnvek.knittools.domain.model

const val WEB_PATTERN_SHARED_TEXT_MAX_LENGTH = 16 * 1_024

private const val WEB_PATTERN_SHARED_SUBJECT_MAX_LENGTH = 4 * 1_024
private val SHARED_URL_PATTERN = Regex("""(?i)\b[a-z][a-z0-9+.-]*(://[^\s<>\"]+)?""")
private val POTENTIAL_UNSUPPORTED_URL_PATTERN =
    Regex("""(?i)\b[a-z][a-z0-9+.-]*(:(?![a-z][a-z0-9+.-]*://)[^\s<>\"]+)?""")

private val ADJACENT_URL_WRAPPER = Regex("""(?i)(?<=[)\]}]),?[(\[{]+(?=[a-z][a-z0-9+.-]*://)""")

private fun Regex.urlRanges(text: CharSequence): Sequence<IntRange> =
    sequence {
        var startIndex = 0
        while (true) {
            val match = findAll(text, startIndex).firstOrNull { it.groups[1] != null } ?: break
            startIndex = match.sharedUrlEnd(text)
            yield(match.range.first until startIndex)
        }
    }

sealed interface WebPatternShareParseResult {
    data class WebLink(
        val url: WebPatternUrl,
        val titleSuggestion: String,
    ) : WebPatternShareParseResult

    data class Ravelry(
        val url: WebPatternUrl,
        val titleSuggestion: String,
    ) : WebPatternShareParseResult

    data object Empty : WebPatternShareParseResult

    data object Invalid : WebPatternShareParseResult

    data object Ambiguous : WebPatternShareParseResult

    data object TooLong : WebPatternShareParseResult
}

// Syöterajat ja tyypitetyt virheet palautetaan ennen muuta käsittelyä.
@Suppress("ReturnCount")
fun parseWebPatternSharedText(
    text: CharSequence?,
    subject: String?,
): WebPatternShareParseResult {
    if ((text?.length ?: 0) > WEB_PATTERN_SHARED_TEXT_MAX_LENGTH ||
        subject.orEmpty().length > WEB_PATTERN_SHARED_SUBJECT_MAX_LENGTH
    ) {
        return WebPatternShareParseResult.TooLong
    }
    if (text.isNullOrBlank()) return WebPatternShareParseResult.Empty
    val potentialUrls = POTENTIAL_UNSUPPORTED_URL_PATTERN.urlRanges(text)
    if (potentialUrls.any { it.exceedsSharedUrlLimit(text) }) {
        return WebPatternShareParseResult.TooLong
    }

    val distinctUrls = linkedMapOf<String, WebPatternUrl>()
    for (range in SHARED_URL_PATTERN.urlRanges(text)) {
        val candidate = text.subSequence(range.first, range.last + 1).toString().sharedUrlCandidate(text, range)
        val validation =
            validateWebPatternUrl(candidate) as? WebPatternUrlValidation.Valid
                ?: return WebPatternShareParseResult.Invalid
        distinctUrls.putIfAbsent(validation.value.canonicalUrl, validation.value)
    }
    if (distinctUrls.isEmpty()) {
        return if (potentialUrls.any()) {
            WebPatternShareParseResult.Invalid
        } else {
            WebPatternShareParseResult.Empty
        }
    }
    if (distinctUrls.size > 1) return WebPatternShareParseResult.Ambiguous

    val url = distinctUrls.values.singleOrNull() ?: return WebPatternShareParseResult.Invalid
    val titleSuggestion = sanitizeSharedWebPatternTitle(subject)
    return if (url.isRavelryPattern) {
        WebPatternShareParseResult.Ravelry(url, titleSuggestion)
    } else {
        WebPatternShareParseResult.WebLink(url, titleSuggestion)
    }
}

private fun IntRange.exceedsSharedUrlLimit(text: CharSequence): Boolean {
    if (last - first + 1 <= WEB_PATTERN_URL_MAX_LENGTH) return false
    val value = text.subSequence(first, last + 1).toString()
    val unwrapped = value.trimExplicitWrappers(text, first)
    if (unwrapped.length <= WEB_PATTERN_URL_MAX_LENGTH) return false
    val sentenceUrl = value.trimEnd { it in SHARED_SENTENCE_PUNCTUATION }
    return sentenceUrl.length > WEB_PATTERN_URL_MAX_LENGTH ||
        sentenceUrl != value.sharedUrlCandidate(text, this)
}

private fun MatchResult.sharedUrlEnd(text: CharSequence): Int {
    val urlStart = range.first
    val preceding = text.getOrNull(urlStart - 1) ?: return range.last + 1
    if (preceding !in SHARED_OPENING_DELIMITERS) return range.last + 1
    val token = value
    for (wrapper in ADJACENT_URL_WRAPPER.findAll(token)) {
        val previous = token.substring(0, wrapper.range.first)
        if (previous != previous.trimExplicitWrappers(text, urlStart)) return urlStart + wrapper.range.first
    }
    return range.last + 1
}

private fun String.sharedUrlCandidate(
    text: CharSequence,
    range: IntRange,
): String {
    val hasSurroundingText =
        (range.first - 1 downTo 0)
            .asSequence()
            .map {
                text[it]
            }.takeWhile { it != '\n' && it != '\r' }
            .any(Char::isLetterOrDigit) ||
            (range.last + 1 until text.length)
                .asSequence()
                .map {
                    text[it]
                }.takeWhile { it != '\n' && it != '\r' }
                .any(Char::isLetterOrDigit)
    val precedingCharacter = text.getOrNull(range.first - 1)
    val followingCharacter = text.getOrNull(range.last + 1)
    val pairedWrapper =
        (precedingCharacter == '<' && followingCharacter == '>') ||
            (precedingCharacter == '"' && followingCharacter == '"')
    return if (pairedWrapper) {
        this
    } else {
        val unwrapped = trimExplicitWrappers(text, range.first)
        if (unwrapped != this || !hasSurroundingText || '?' in this || '#' in this) {
            unwrapped
        } else {
            dropUnmatchedClosingSuffix().trimEnd { it in SHARED_SENTENCE_PUNCTUATION }
        }
    }
}

private fun sanitizeSharedWebPatternTitle(subject: String?): String {
    if (subject == null) return ""
    return (validateWebPatternTitle(subject) as? WebPatternTitleValidation.Valid)?.value.orEmpty()
}

private fun String.trimExplicitWrappers(
    text: CharSequence,
    start: Int,
): String {
    val preceding = text.getOrNull(start - 1) ?: return this
    if (preceding !in SHARED_OPENING_DELIMITERS) return trimExplicitWrapper(preceding)
    var wrapperStart = start - 1
    while (wrapperStart > 0 && text[wrapperStart - 1] in SHARED_OPENING_DELIMITERS) wrapperStart--
    val balances = delimiterBalances()
    var end = length
    for (index in wrapperStart until start) {
        val wrapper = SHARED_OPENING_DELIMITERS.indexOf(text[index])
        var close = end - 1
        while (close >= 0 && this[close] in SHARED_SENTENCE_PUNCTUATION) close--
        if (close < 0 || this[close] != SHARED_CLOSING_DELIMITERS[wrapper] || balances[wrapper] <= 0) break
        balances[wrapper]--
        end = close
    }
    return substring(0, end)
}

private fun String.trimExplicitWrapper(precedingCharacter: Char?): String {
    val closingQuote =
        when (precedingCharacter) {
            '\'' -> '\''
            '“' -> '”'
            '‘' -> '’'
            else -> null
        }
    if (closingQuote != null) {
        val quoted = trimEnd { it in SHARED_SENTENCE_PUNCTUATION }
        if (quoted.endsWith(closingQuote)) return quoted.dropLast(1)
    }
    return this
}

private fun String.dropUnmatchedClosingSuffix(): String {
    val delimiterBalances = delimiterBalances()
    var trimmedEnd = length
    var index = lastIndex
    var trimming = true
    while (index >= 0 && trimming) {
        val delimiterIndex = SHARED_CLOSING_DELIMITERS.indexOf(this[index])
        when {
            this[index] in SHARED_SENTENCE_PUNCTUATION -> {
                index -= 1
            }

            delimiterIndex >= 0 && delimiterBalances[delimiterIndex] > 0 -> {
                delimiterBalances[delimiterIndex] -= 1
                trimmedEnd = index
                index -= 1
            }

            else -> {
                trimming = false
            }
        }
    }
    return if (trimmedEnd == length) this else substring(0, trimmedEnd)
}

private fun String.delimiterBalances(): IntArray =
    IntArray(SHARED_CLOSING_DELIMITERS.length).also { balances ->
        for (character in this) {
            val openingIndex = SHARED_OPENING_DELIMITERS.indexOf(character)
            if (openingIndex >= 0) balances[openingIndex] -= 1

            val closingIndex = SHARED_CLOSING_DELIMITERS.indexOf(character)
            if (closingIndex >= 0) balances[closingIndex] += 1
        }
    }

private const val SHARED_OPENING_DELIMITERS = "([{"
private const val SHARED_CLOSING_DELIMITERS = ")]}"
private const val SHARED_SENTENCE_PUNCTUATION = ".,!;:"
