package com.finnvek.knittools.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebPatternTextTest {
    @Test
    fun `title is trimmed and preserves capitalization`() {
        val result = validateWebPatternTitle("  Cozy Cardigan  ")

        assertEquals("Cozy Cardigan", (result as WebPatternTitleValidation.Valid).value)
    }

    @Test
    fun `title rejects blank unsafe characters and values over 120 units`() {
        listOf(
            "   ",
            "Line\nbreak",
            "Tabbed\tname",
            "Control\u0000name",
            "Line\u2028separator",
            "Paragraph\u2029separator",
            "Bidi\u202Ename",
            "a".repeat(WEB_PATTERN_TEXT_MAX_LENGTH + 1),
        ).forEach { value ->
            assertTrue(validateWebPatternTitle(value) is WebPatternTitleValidation.Invalid)
        }
    }

    @Test
    fun `designer is optional trimmed and uses the same safe boundary`() {
        assertEquals("", validDesigner("   "))
        assertEquals("Jane Doe", validDesigner("  Jane Doe  "))
        listOf(
            "Line\nbreak",
            "Tabbed\tname",
            "Control\u0000name",
            "Line\u2028separator",
            "Paragraph\u2029separator",
            "Bidi\u2066name",
            "a".repeat(WEB_PATTERN_TEXT_MAX_LENGTH + 1),
        ).forEach { value ->
            assertTrue(validateWebPatternDesigner(value) is WebPatternDesignerValidation.Invalid)
        }
    }

    @Test
    fun `title and designer accept exactly 120 units`() {
        val boundary = "a".repeat(WEB_PATTERN_TEXT_MAX_LENGTH)

        assertEquals(boundary, (validateWebPatternTitle(boundary) as WebPatternTitleValidation.Valid).value)
        assertEquals(boundary, (validateWebPatternDesigner(boundary) as WebPatternDesignerValidation.Valid).value)
    }

    @Test
    fun `WEB_LINK has a stable persisted value`() {
        assertEquals("WEB_LINK", SavedPatternSource.WebLink.persistedValue)
        assertEquals(SavedPatternSource.WebLink, SavedPatternSource.fromPersistedValue("WEB_LINK"))
    }

    @Test
    fun `web source and compatible legacy OTHER expose one validated URL seam`() {
        val web =
            pattern(
                source = SavedPatternSource.WebLink,
                originalUrl = "https://Example.com/Pattern",
            )
        val legacy =
            pattern(
                source = SavedPatternSource.Other,
                originalUrl = "https://example.com/legacy",
            )

        assertTrue(web.isWebPatternCompatible)
        assertEquals("example.com", web.webPatternUrlOrNull?.host)
        assertTrue(legacy.isWebPatternCompatible)
        assertEquals("https://example.com/legacy", legacy.webPatternUrlOrNull?.originalUrl)
        val invalidOriginal = legacy.copy(originalUrl = "legacy value")
        assertEquals("https://example.com/legacy", invalidOriginal.webPatternUrlOrNull?.originalUrl)
    }

    @Test
    fun `legacy boundary rejects local invalid and Ravelry OTHER records`() {
        val local =
            pattern(
                source = SavedPatternSource.Other,
                originalUrl = "https://example.com/pattern",
                localPdfUri = "content://pattern.pdf",
            )
        val invalid = pattern(source = SavedPatternSource.Other, originalUrl = "not a URL")
        val ravelry =
            pattern(
                source = SavedPatternSource.Other,
                originalUrl = "https://www.ravelry.com/patterns/library/cozy-hat",
            )

        listOf(local, invalid, ravelry).forEach { savedPattern ->
            assertFalse(savedPattern.isWebPatternCompatible)
            assertNull(savedPattern.webPatternUrlOrNull)
        }
    }

    @Test
    fun `unknown persisted source is not reclassified as editable web metadata`() {
        val unknown =
            pattern(
                source = SavedPatternSource.fromPersistedValue("FUTURE_SOURCE"),
                originalUrl = "https://example.com/pattern",
            )

        assertEquals(SavedPatternSource.Unknown, unknown.source)
        assertFalse(unknown.isWebPatternCompatible)
    }

    @Test
    fun `share parser accepts a plain URL and ordinary surrounding punctuation`() {
        val plain = parseWebPatternSharedText("https://example.com/Pattern?Size=XL#Notes", null)
        val surrounded =
            parseWebPatternSharedText(
                "Try this pattern (https://example.com/cozy-cardigan).",
                "  Cozy Cardigan  ",
            )

        assertEquals(
            "https://example.com/Pattern?Size=XL#Notes",
            (plain as WebPatternShareParseResult.WebLink).url.originalUrl,
        )
        surrounded as WebPatternShareParseResult.WebLink
        assertEquals("https://example.com/cozy-cardigan", surrounded.url.originalUrl)
        assertEquals("Cozy Cardigan", surrounded.titleSuggestion)
    }

    @Test
    fun standaloneUrlKeepsItsPunctuationAfterATitleLine() {
        val url = "https://example.com/pattern!"
        val link = parseWebPatternSharedText("Pattern title\n$url", null) as WebPatternShareParseResult.WebLink
        assertEquals(url, link.url.originalUrl)
    }

    @Test
    fun `paired typographic quotes do not become part of the shared link`() {
        val url = "https://example.com/shawl"
        for (text in listOf("“$url”", "‘$url’.")) {
            val link = parseWebPatternSharedText(text, null) as WebPatternShareParseResult.WebLink
            assertEquals(url, link.url.originalUrl)
        }
    }

    @Test
    fun `share punctuation trimming preserves unambiguous URL content`() {
        val plainPath = parseWebPatternSharedText("https://example.com/pattern!", null)
        val queryAndFragment =
            parseWebPatternSharedText(
                "Try https://example.com/pattern?note=important!#part!",
                null,
            )
        val balancedPath =
            parseWebPatternSharedText(
                "Try https://example.com/pattern_(knit).",
                null,
            )
        val unmatchedSuffix =
            parseWebPatternSharedText(
                "Try https://example.com/pattern)]}.,!;:",
                null,
            )

        assertEquals(
            "https://example.com/pattern!",
            (plainPath as WebPatternShareParseResult.WebLink).url.originalUrl,
        )
        assertEquals(
            "https://example.com/pattern?note=important!#part!",
            (queryAndFragment as WebPatternShareParseResult.WebLink).url.originalUrl,
        )
        assertEquals(
            "https://example.com/pattern_(knit)",
            (balancedPath as WebPatternShareParseResult.WebLink).url.originalUrl,
        )
        assertEquals(
            "https://example.com/pattern",
            (unmatchedSuffix as WebPatternShareParseResult.WebLink).url.originalUrl,
        )
    }

    @Test
    fun `a bare closing parenthesis is retained in a shared URL query`() {
        val url = "https://example.com/pattern?size=small)"
        val plain = parseWebPatternSharedText(url, null) as WebPatternShareParseResult.WebLink
        val wrapped = parseWebPatternSharedText("($url)", null) as WebPatternShareParseResult.WebLink

        assertEquals(url, plain.url.originalUrl)
        assertEquals(url, wrapped.url.originalUrl)
    }

    @Test
    fun `share parser accepts the 2048 character URL boundary`() {
        val prefix = "https://example.com/"
        val boundaryUrl = prefix + "a".repeat(WEB_PATTERN_URL_MAX_LENGTH - prefix.length)

        listOf(
            boundaryUrl,
            "Pattern ($boundaryUrl)",
            "Pattern <$boundaryUrl>",
            "Pattern $boundaryUrl.",
        ).forEach { input ->
            val result = parseWebPatternSharedText(input, null) as WebPatternShareParseResult.WebLink
            assertEquals(boundaryUrl, result.url.originalUrl)
        }
    }

    @Test
    fun `explicit wrappers preserve the punctuation inside the URL`() {
        val url = "https://example.com/design!"
        listOf("Pattern <$url>", "Pattern ($url).", "Pattern \"$url\"").forEach { input ->
            val result = parseWebPatternSharedText(input, null) as WebPatternShareParseResult.WebLink
            assertEquals(url, result.url.originalUrl)
        }
    }

    @Test
    fun `share parser skips a long hyphenated word before a link`() {
        val url = "https://example.com/pattern"
        val text = "a-".repeat((WEB_PATTERN_SHARED_TEXT_MAX_LENGTH - url.length - 1) / 2) + " " + url
        val parsed = parseWebPatternSharedText(text, null) as WebPatternShareParseResult.WebLink
        assertEquals(url, parsed.url.originalUrl)
    }

    @Test
    fun `share parser rejects overlong URL representations before normalization`() {
        val prefix = "https://example.com/"
        val boundaryUrl = prefix + "a".repeat(WEB_PATTERN_URL_MAX_LENGTH - prefix.length)
        val labeled = parseWebPatternSharedText("Pattern:$boundaryUrl", null) as WebPatternShareParseResult.WebLink
        assertEquals(boundaryUrl, labeled.url.originalUrl)
        val overLimitUrl = boundaryUrl + "a"
        val overLimitHiddenByDelimiter = boundaryUrl + ")"
        val overLimitHiddenAfterApostrophe =
            "https://example.com/a'" + "b".repeat(WEB_PATTERN_URL_MAX_LENGTH)

        assertTrue(
            parseWebPatternSharedText(overLimitUrl, null) is WebPatternShareParseResult.TooLong,
        )
        assertTrue(
            parseWebPatternSharedText(overLimitHiddenByDelimiter, null) is WebPatternShareParseResult.TooLong,
        )
        assertTrue(
            parseWebPatternSharedText(
                "$overLimitHiddenByDelimiter https://example.com/safe",
                null,
            ) is WebPatternShareParseResult.TooLong,
        )
        assertTrue(
            validateWebPatternUrl("https://example.com/a'b") is WebPatternUrlValidation.Valid,
        )
        assertTrue(overLimitHiddenAfterApostrophe.length > WEB_PATTERN_URL_MAX_LENGTH)
        assertTrue(
            parseWebPatternSharedText(overLimitHiddenAfterApostrophe, null) is WebPatternShareParseResult.TooLong,
        )
    }

    @Test
    fun `share parser rejects delimiter heavy 16 KiB URL before trimming`() {
        val prefix = "https://example.com/pattern"
        val hostileUrl = prefix + ")".repeat(WEB_PATTERN_SHARED_TEXT_MAX_LENGTH - prefix.length)

        assertEquals(WEB_PATTERN_SHARED_TEXT_MAX_LENGTH, hostileUrl.length)
        assertTrue(
            parseWebPatternSharedText(hostileUrl, null) is WebPatternShareParseResult.TooLong,
        )
    }

    @Test
    fun `share parser deduplicates repeated canonical URL occurrences`() {
        val result =
            parseWebPatternSharedText(
                "https://EXAMPLE.com:443/pattern and https://example.com/pattern",
                null,
            )

        assertEquals(
            "https://EXAMPLE.com:443/pattern",
            (result as WebPatternShareParseResult.WebLink).url.originalUrl,
        )
    }

    @Test
    fun `share parser preserves apostrophes within URLs and removes paired prose quotes`() {
        val first = "https://example.com/a'b"
        val second = "https://example.com/a'c"
        assertEquals(
            first,
            (parseWebPatternSharedText("Try '$first'.", null) as WebPatternShareParseResult.WebLink).url.originalUrl,
        )
        assertEquals(WebPatternShareParseResult.Ambiguous, parseWebPatternSharedText("$first $second", null))
    }

    @Test
    fun `share parser handles many short URL matches at the shared text limit`() {
        val firstUrl = "https://EXAMPLE.com:443/pattern"
        val duplicateUrl = "https://example.com/pattern"
        val repeatedUrls = "$firstUrl. $duplicateUrl "
        val repeated = repeatedUrls.repeat(WEB_PATTERN_SHARED_TEXT_MAX_LENGTH / repeatedUrls.length)
        val text = repeated.padEnd(WEB_PATTERN_SHARED_TEXT_MAX_LENGTH)

        assertEquals(WEB_PATTERN_SHARED_TEXT_MAX_LENGTH, text.length)
        val result = parseWebPatternSharedText(text, "  Cozy Cardigan  ")

        assertEquals(firstUrl, (result as WebPatternShareParseResult.WebLink).url.originalUrl)
        assertEquals("Cozy Cardigan", result.titleSuggestion)
        assertTrue(parseWebPatternSharedText("$text ", null) is WebPatternShareParseResult.TooLong)
    }

    @Test
    fun `share parser separates adjacent wrappers and preserves parentheses within URLs`() {
        val first = "https://example.com/p(q)"
        val second = "https://example.org/chart"
        val nested = parseWebPatternSharedText("([($first)])", null) as WebPatternShareParseResult.WebLink
        assertEquals(first, nested.url.originalUrl)
        assertEquals(WebPatternShareParseResult.Ambiguous, parseWebPatternSharedText("($first)($second)", null))
        assertEquals(WebPatternShareParseResult.Ambiguous, parseWebPatternSharedText("($first),($second)", null))
        assertEquals(WebPatternShareParseResult.Ambiguous, parseWebPatternSharedText("(($first))[$second]", null))

        val embedded = "https://example.com/chart?next=($second)"
        val link = parseWebPatternSharedText("($embedded)", null) as WebPatternShareParseResult.WebLink
        assertEquals(embedded, link.url.originalUrl)
    }

    @Test
    fun `share parser applies the length limit to each adjacent wrapped URL`() {
        val url = "https://example.com/".padEnd(WEB_PATTERN_URL_MAX_LENGTH, 'a')
        val otherUrl = url.replace("example.com", "example.org")
        val repeated = parseWebPatternSharedText("($url)[$url]", null) as WebPatternShareParseResult.WebLink
        assertEquals(url, repeated.url.originalUrl)
        assertEquals(WebPatternShareParseResult.Ambiguous, parseWebPatternSharedText("($url)[$otherUrl]", null))
        assertEquals(WebPatternShareParseResult.TooLong, parseWebPatternSharedText("($url)[${otherUrl}a]", null))
    }

    @Test
    fun `share parser rejects multiple distinct URLs including mixed Ravelry`() {
        assertTrue(
            parseWebPatternSharedText(
                "https://example.com/one https://example.com/two",
                null,
            ) is WebPatternShareParseResult.Ambiguous,
        )
        assertTrue(
            parseWebPatternSharedText(
                "https://www.ravelry.com/patterns/library/cozy-hat https://example.com/other",
                null,
            ) is WebPatternShareParseResult.Ambiguous,
        )
        assertTrue(
            parseWebPatternSharedText(
                "https://example.com/one https://example.com/two https://example.com/%GG",
                null,
            ) is WebPatternShareParseResult.Invalid,
        )
    }

    @Test
    fun `share parser preserves Ravelry precedence`() {
        val result =
            parseWebPatternSharedText(
                "Pattern: https://www.ravelry.com/patterns/library/cozy-hat?buy=1",
                "Cozy Hat",
            )

        result as WebPatternShareParseResult.Ravelry
        assertEquals("https://www.ravelry.com/patterns/library/cozy-hat?buy=1", result.url.originalUrl)
        assertEquals("Cozy Hat", result.titleSuggestion)
    }

    @Test
    fun `share accepts formatted text and checks its length before reading it`() {
        val url = "https://example.com/pattern"
        assertEquals(parseWebPatternSharedText(url, null), parseWebPatternSharedText(StringBuilder(url), null))
        val overLimit =
            object : CharSequence by "" {
                override val length = WEB_PATTERN_SHARED_TEXT_MAX_LENGTH + 1

                override fun toString(): String = error("Oversized text must not be copied")
            }
        assertEquals(WebPatternShareParseResult.TooLong, parseWebPatternSharedText(overLimit, null))
    }

    @Test
    fun `share parser distinguishes empty invalid and oversized input`() {
        assertTrue(parseWebPatternSharedText("  ", null) is WebPatternShareParseResult.Empty)
        assertTrue(
            parseWebPatternSharedText("ftp://example.com/pattern", null) is WebPatternShareParseResult.Invalid,
        )
        assertTrue(
            parseWebPatternSharedText("https://example.com/%GG", null) is WebPatternShareParseResult.Invalid,
        )
        assertTrue(
            parseWebPatternSharedText("a".repeat(WEB_PATTERN_SHARED_TEXT_MAX_LENGTH + 1), null) is
                WebPatternShareParseResult.TooLong,
        )
        assertEquals(
            WebPatternShareParseResult.TooLong,
            parseWebPatternSharedText(" ".repeat(WEB_PATTERN_SHARED_TEXT_MAX_LENGTH + 1), null),
        )
        val url = "https://example.com/pattern"
        assertTrue(parseWebPatternSharedText(url, "a".repeat(4_096)) is WebPatternShareParseResult.WebLink)
        assertEquals(WebPatternShareParseResult.TooLong, parseWebPatternSharedText(url, "a".repeat(4_097)))
    }

    @Test
    fun `unsafe blank and overlong subjects yield no title suggestion`() {
        val blank = sharedWebLink(subject = "   ")
        val unsafe = sharedWebLink(subject = "Bad\nTitle")
        val overlong = sharedWebLink(subject = "a".repeat(WEB_PATTERN_TEXT_MAX_LENGTH + 1))

        assertEquals("", blank.titleSuggestion)
        assertEquals("", unsafe.titleSuggestion)
        assertEquals("", overlong.titleSuggestion)
    }

    private fun validDesigner(value: String): String =
        (validateWebPatternDesigner(value) as WebPatternDesignerValidation.Valid).value

    private fun sharedWebLink(subject: String): WebPatternShareParseResult.WebLink =
        parseWebPatternSharedText("https://example.com/pattern", subject) as WebPatternShareParseResult.WebLink

    private fun pattern(
        source: SavedPatternSource,
        originalUrl: String,
        localPdfUri: String? = null,
    ): SavedPattern =
        SavedPattern(
            source = source,
            name = "Pattern",
            designerName = "",
            originalUrl = originalUrl,
            canonicalUrl = originalUrl,
            localPdfUri = localPdfUri,
        )
}
