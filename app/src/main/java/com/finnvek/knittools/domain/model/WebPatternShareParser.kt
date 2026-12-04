package com.finnvek.knittools.domain.model

const val WEB_PATTERN_SHARED_TEXT_MAX_LENGTH = 16 * 1_024

private const val WEB_PATTERN_SHARED_SUBJECT_MAX_LENGTH = 4 * 1_024
private val SHARED_URL_PATTERN = Regex("""(?i)\b[a-z][a-z0-9+.-]*(://[^\s<>\"]+)?""")
private val POTENTIAL_UNSUPPORTED_URL_PATTERN = Regex("""(?i)\b[a-z][a-z0-9+.-]*(:[^\s<>\"]+)?""")

// Consume scheme-like words without a colon once, including words with internal hyphens.
private fun Regex.urlMatches(text: CharSequence): Sequence<MatchResult> = findAll(text).filter { it.groups[1] != null }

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
    val firstTextIndex = text.indexOfFirst(Char::isLetterOrDigit)
    val lastTextIndex = text.indexOfLast(Char::isLetterOrDigit)
    val potentialUrls = POTENTIAL_UNSUPPORTED_URL_PATTERN.urlMatches(text)
    if (potentialUrls.any { it.exceedsSharedUrlLimit(text, firstTextIndex, lastTextIndex) }) {
        return WebPatternShareParseResult.TooLong
    }

    val distinctUrls = linkedMapOf<String, WebPatternUrl>()
    var foundMatch = false
    for (match in SHARED_URL_PATTERN.urlMatches(text)) {
        foundMatch = true
        val candidate = match.sharedUrlCandidate(text, firstTextIndex, lastTextIndex)
        val validation =
            validateWebPatternUrl(candidate) as? WebPatternUrlValidation.Valid
                ?: return WebPatternShareParseResult.Invalid
        distinctUrls.putIfAbsent(validation.value.canonicalUrl, validation.value)
    }
    if (!foundMatch) {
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

private fun MatchResult.exceedsSharedUrlLimit(
    text: CharSequence,
    firstTextIndex: Int,
    lastTextIndex: Int,
): Boolean {
    if (value.length <= WEB_PATTERN_URL_MAX_LENGTH) return false
    val unwrapped = value.trimExplicitWrapper(text.getOrNull(range.first - 1))
    if (unwrapped.length <= WEB_PATTERN_URL_MAX_LENGTH) return false
    val sentenceUrl = value.trimEnd { it in SHARED_SENTENCE_PUNCTUATION }
    return sentenceUrl.length > WEB_PATTERN_URL_MAX_LENGTH ||
        sentenceUrl != sharedUrlCandidate(text, firstTextIndex, lastTextIndex)
}

private fun MatchResult.sharedUrlCandidate(
    text: CharSequence,
    firstTextIndex: Int,
    lastTextIndex: Int,
): String {
    val hasSurroundingText =
        firstTextIndex < range.first || lastTextIndex > range.last
    val precedingCharacter = text.getOrNull(range.first - 1)
    val followingCharacter = text.getOrNull(range.last + 1)
    val pairedWrapper =
        (precedingCharacter == '<' && followingCharacter == '>') ||
            (precedingCharacter == '"' && followingCharacter == '"')
    return if (pairedWrapper) {
        value
    } else {
        value.trimSharedUrlPunctuation(hasSurroundingText, precedingCharacter)
    }
}

private fun sanitizeSharedWebPatternTitle(subject: String?): String {
    if (subject == null) return ""
    return (validateWebPatternTitle(subject) as? WebPatternTitleValidation.Valid)?.value.orEmpty()
}

private fun String.trimSharedUrlPunctuation(
    hasSurroundingText: Boolean,
    precedingCharacter: Char?,
): String {
    val unwrapped = trimExplicitWrapper(precedingCharacter)
    if (unwrapped != this) return unwrapped
    if (!hasSurroundingText || '?' in this || '#' in this) return this
    return dropUnmatchedClosingSuffix().trimEnd { it in SHARED_SENTENCE_PUNCTUATION }
}

private fun String.trimExplicitWrapper(precedingCharacter: Char?): String {
    val openingDelimiterIndex = precedingCharacter?.let { SHARED_OPENING_DELIMITERS.indexOf(it) } ?: -1
    if (openingDelimiterIndex >= 0) return dropUnmatchedClosingSuffix(openingDelimiterIndex)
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

private fun String.dropUnmatchedClosingSuffix(wrapperIndex: Int? = null): String {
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
                if (wrapperIndex != null) return if (delimiterIndex == wrapperIndex) substring(0, index) else this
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
