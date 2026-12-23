package com.finnvek.knittools.ui

import com.finnvek.knittools.ProjectSourceFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * Lukitsee yhtenäisen ulkoasun: näkymät eivät määrittele omia korttivärejä, osio-otsikoita,
 * tekstikenttävärejä tai valintakorostuksia, vaan käyttävät yhteisiä komponentteja ja
 * `knitToolsColors`-tokeneita. Sallitut poikkeukset on lueteltu tarkalla määrällä, jotta uusi
 * paikallinen kopio kaatuu testiin eikä huku vanhojen sekaan.
 */
class UiConsistencySourceTest {
    @Test
    fun `main step uses shared face and form without modifying image buttons`() {
        val workspace = screenSources().getValue("counter/CounterWorkspaceSections.kt")
        val sheet = screenSources().getValue("counter/MainCounterStepSheet.kt")
        assertTrue(workspace.contains("CounterStepButtonFace("))
        assertFalse(workspace.contains("SegmentedToggle("))
        assertFalse(workspace.contains("drawCircle("))
        assertTrue(sheet.contains("FormSheet("))
        assertTrue(sheet.contains("SegmentedToggle("))
        assertTrue(sheet.contains("NumberInputField("))
        assertEquals(3, Regex("CounterImageButton\\(").findAll(workspace).count())
    }

    @Test
    fun `page-level notes use the shared InfoNote`() {
        val pages = screenSources()
        val notes =
            mapOf(
                "chartsymbols/ChartSymbolScreen.kt" to "R.string.chart_symbols_disclaimer",
                "yarn/YarnEstimatorScreen.kt" to "R.string.extra_skein_note",
                "needles/NeedleSizeScreen.kt" to "R.string.needle_size_disclaimer",
                "gauge/GaugeScreen.kt" to "task.warningResource()",
            )
        notes.forEach { (page, body) ->
            val source = pages.getValue(page)
            assertTrue(page, source.contains(Regex("InfoNote\\(\\s*text = stringResource\\(" + Regex.escape(body))))
        }
    }

    @Test
    fun `screens use card tokens instead of raw surface roles`() {
        // Laskurin omat ohjaimet (askelpainikkeet, toistolaskuri, edistymisraita) eivät ole kortteja.
        assertOnlyAllowed(
            Regex("""colorScheme\.(surfaceVariant|surfaceContainer\w*|secondaryContainer)\b"""),
            mapOf(
                "counter/CounterWorkspaceSections.kt" to 2,
                "counter/MultiCounterComponents.kt" to 1,
            ),
            "Käytä knitToolsColors.cardContainer / cardContainerColor(selected) / tableHeaderContainer",
        )
    }

    @Test
    fun `screens use SectionLabel instead of private uppercase headers`() {
        // Sallitut: toistolaskurin nimike ja Insightsin tilastosarakkeen nimike. Projektin nimeä ei muuteta
        // versaaleiksi missään, myös laskurin yläpalkki näyttää sen kuten projektinäkymä.
        assertOnlyAllowed(
            Regex("""\.localizedUppercase\(\)"""),
            mapOf(
                "counter/CounterWorkspaceSections.kt" to 1,
                "insights/InsightsSections.kt" to 1,
            ),
            "Käytä ui/components/SectionLabel-komponenttia",
        )
    }

    @Test
    fun `project names keep their casing in section labels`() {
        // SectionLabel muuttaa tekstin versaaleiksi; projektin nimi kulkee ProjectNameLabelin kautta.
        assertOnlyAllowed(
            Regex("""SectionLabel\(\s*(text\s*=\s*)?[\w.]*(projectName|project\.name)\b"""),
            emptyMap(),
            "Käytä ProjectNameLabel-komponenttia: projektin nimeä ei muuteta versaaleiksi",
        )
    }

    @Test
    fun `sheets use SheetTitle and the shared surface`() {
        // Projektin toimintosheetin otsikkona toimii projektikortti (ProjectOverviewLink).
        val titleExceptions = setOf("counter/ProjectActionsBottomSheet.kt")
        // Kommentit ja merkkijonot pois: kommentoitu "SheetTitle(" ei saa hyväksyä otsikotonta sheetiä.
        val sources = (screenSources() + componentSources()).mapValues { (_, text) -> text.codeOnly() }
        // Otsikko tarkistetaan jokaisen sheetin omasta sisällöstä: yksi otsikko ei saa kelvata
        // saman tiedoston kaikille sheeteille. Sisältö voi olla saman tiedoston apufunktiossa.
        val withoutTitle =
            sources
                .filterKeys { it !in titleExceptions }
                .mapValues { (_, text) ->
                    sheetCall.findAll(text).count { match ->
                        val arguments = callArguments(text, match.range.last)
                        val end = match.range.last + arguments.length + 1
                        val named =
                            topLevelArguments(arguments).firstOrNull {
                                it.substringBefore('=').trim() ==
                                    "content"
                            }
                        val next = (end until text.length).firstOrNull { !text[it].isWhitespace() }
                        val content =
                            when {
                                named != null -> named.substringAfter('=')
                                next != null && text[next] == '{' -> trailingBlock(text, next)
                                else -> ""
                            }
                        !hasSheetTitle(text, content)
                    }
                }.filterValues { it > 0 }
        assertEquals("Käytä SheetTitlea jokaisen sheetin otsikkona", emptyMap<String, Int>(), withoutTitle)

        val withoutSurface =
            sources
                .mapValues { (_, text) ->
                    sheetCall.findAll(text).count { match ->
                        !hasSharedSheetSurface(callArguments(text, match.range.last))
                    }
                }.filterValues { it > 0 }
        assertEquals(
            "Sheetin pohja on colorScheme.surface kuten muissa sheeteissä",
            emptyMap<String, Int>(),
            withoutSurface,
        )
    }

    @Test
    fun `sheet surface check requires the complete Material surface value`() {
        assertTrue(hasSharedSheetSurface("(containerColor = MaterialTheme.colorScheme.surface,"))
        assertFalse(hasSharedSheetSurface("(x = nested(containerColor = MaterialTheme.colorScheme.surface," + ")"))
        assertFalse(hasSharedSheetSurface("(containerColor = MaterialTheme.colorScheme.surfaceVariant,"))
        assertFalse(hasSharedSheetSurface("(containerColor = MaterialTheme.colorScheme.surfaceContainer,"))
    }

    @Test
    fun `sheet title lookup uses only the helper called by the sheet`() {
        val helpers =
            """
            private fun Untitled() = Text("No title")
            private fun Titled() { SheetTitle(text = title) }
            """.trimIndent().codeOnly()

        assertFalse(hasSheetTitle(helpers, "{ Untitled() }"))
        assertTrue(hasSheetTitle(helpers, "{ Titled() }"))
        assertFalse(hasSheetTitle(helpers + "\nfun Titled(id: Int) {}", "{ Titled(1) }"))
    }

    @Test
    fun `a nested modal title does not title the outer modal`() {
        val nested = "ModalBottomSheet(onDismissRequest = {}) { SheetTitle(text = title) }"
        val helper = "private fun NestedSheet() { $nested }"

        assertFalse(hasSheetTitle("", "{ $nested }"))
        assertFalse(hasSheetTitle(helper, "{ NestedSheet() }"))
        assertTrue(hasSheetTitle("", "{ SheetTitle(text = outerTitle); $nested }"))
    }

    @Test
    fun `title check ignores titles in nested comments and strings`() {
        val untitled =
            listOf(
                "ModalBottomSheet(onDismissRequest = {}) {",
                "    /* ulompi /* sisempi */ SheetTitle(text = otsikko) */",
                "    Text(\"SheetTitle(\")",
                "    Text(\"\${if (show) \"SheetTitle(\" else \"\"}\")",
                "    // SheetTitle(text = otsikko)",
                "}",
            ).joinToString("\n")

        assertEquals(false, titleCall.containsMatchIn(untitled.codeOnly()))
        assertEquals(true, titleCall.containsMatchIn("SheetTitle(text = otsikko)".codeOnly()))
    }

    @Test
    fun `choices use SegmentedToggle instead of FilterChip`() {
        // Sallittu: PDF-merkintöjen vieritettävä työkalupaletti, jossa tilat ja toiminnot ovat rinnakkain.
        // Myös jaetut komponentit, jottei sirurivi palaa komponentin kautta.
        assertOnlyAllowed(
            Regex("""(?<![\w.])FilterChip\("""),
            mapOf("pattern/PatternAnnotationToolbar.kt" to 1),
            "Käytä SegmentedTogglea tai ProjectFilterPilliä",
            sources = screenSources() + componentSources(),
        )
    }

    @Test
    fun `simple confirmations use ConfirmationDialog`() {
        assertOnlyAllowed(
            Regex("""(?<![\w.])AlertDialog\("""),
            emptyMap(),
            "Käytä ConfirmationDialogia tavallisiin vahvistuksiin (isDestructive poistoille)",
        )
    }

    @Test
    fun `screens use shared text fields`() {
        // The notes screen and its in-counter editor use a continuous writing surface.
        assertOnlyAllowed(
            Regex("""\b(?:TextField|OutlinedTextField)\s*\("""),
            mapOf(
                "counter/CounterScreen.kt" to 1,
                "notes/NotesEditorScreen.kt" to 1,
            ),
            "Use LabeledTextField, NumberInputField, or SearchTextField",
            sources = screenSources().mapValues { (_, text) -> text.codeOnly() },
        )
    }

    @Test
    fun `form labels are outside text fields including shared PDF import`() {
        val sources = screenSources().mapValues { (_, source) -> source.codeOnly() }
        val fields = Regex("""\b(?:TextField|OutlinedTextField)\s*\(""")
        val inlineLabel = Regex("""\blabel\s*=\s*\{""")
        val violations =
            sources
                .filterValues { source ->
                    fields.findAll(source).any { field ->
                        topLevelArguments(callArguments(source, field.range.last)).any { inlineLabel.matchesAt(it, 0) }
                    }
                }.keys
        assertEquals(emptySet<String>(), violations)
        assertTrue(sources.getValue("library/IncomingPdfSheet.kt").contains("LabeledTextField("))
    }

    @Test
    fun `delete and remove menu actions use the destructive color`() {
        val menuCalls = Regex("""\b(DropdownMenuItem|RowMenuAction|FolderMenuItem)\s*\(""")
        val destructiveLabel = Regex("""\bR\.string\.(?:delete\w*|remove\w*|\w+_(?:delete|remove)(?:_action)?)\b""")
        val sources = (screenSources() + componentSources()).mapValues { (_, source) -> source.codeOnly() }
        val violations =
            sources
                .mapValues { (_, source) ->
                    menuCalls
                        .findAll(source)
                        .mapNotNull { menu ->
                            val arguments = callArguments(source, menu.range.last)
                            val label = destructiveLabel.find(arguments)?.value ?: return@mapNotNull null
                            val destructive =
                                if (menu.groupValues[1] == "DropdownMenuItem") {
                                    topLevelArguments(arguments).any {
                                        it.substringBefore('=').trim() in setOf("text", "colors") &&
                                            "MaterialTheme.colorScheme.error" in it
                                    }
                                } else {
                                    topLevelArguments(
                                        arguments,
                                    ).any { it.matches(Regex("""isDestructive\s*=\s*true""")) }
                                }
                            label.takeUnless { destructive }
                        }.toList()
                }.filterValues { it.isNotEmpty() }
        assertEquals(emptyMap<String, List<String>>(), violations)
    }

    @Test
    fun `screens use shared text field colors`() {
        // Muistiinpanoeditori on koko näytön kirjoituspinta ilman kenttää.
        assertOnlyAllowed(
            Regex("""\b(Outlined)?TextFieldDefaults\.colors\("""),
            mapOf("notes/NotesEditorScreen.kt" to 1),
            "Use the shared text field components",
        )
    }

    @Test
    fun `screens use selected card token instead of primary tints`() {
        // Sallittu: PDF-lukijan lukuviivan kaista. Langan In Use -merkki käyttää actionContaineria.
        assertOnlyAllowed(
            Regex("""colorScheme\.primary\.copy\(alpha"""),
            mapOf("pattern/PatternViewerScreen.kt" to 1),
            "Käytä cardContainerColor(selected) tai knitToolsColors.selectedCardContainer / actionContainer",
        )
    }

    @Test
    fun `retired card tokens and section header stay removed`() {
        val sources = screenSources() + componentSources()
        listOf(
            """\bprojectCardContainer\b""",
            """\bprimaryTintContainer\b""",
            """\bprojectActionsSectionHeader\b""",
            // Vanha ikonillinen otsikko; OverviewSectionHeader ja InsightsSectionHeader käyttävät SectionLabelia.
            """(?<![A-Za-z])SectionHeader\(""",
        ).map(::Regex).forEach { retired ->
            val offenders = sources.filter { (_, text) -> retired.containsMatchIn(text) }.keys
            assertEquals("${retired.pattern} palasi: $offenders", emptySet<String>(), offenders)
        }
    }

    @Test
    fun `pro markers use the local resolver and the retired badge stays removed`() {
        val sources = (screenSources() + componentSources()).mapValues { (_, text) -> text.codeOnly() }
        val retired = Regex("""\b(ProBadge|ProBadgeState|proBadgeDescription)\b""")
        assertFalse(componentSources().containsKey("ProBadge.kt"))
        assertEquals(emptySet<String>(), sources.filterValues(retired::containsMatchIn).keys)
        val violations =
            sources
                .mapValues { (_, code) ->
                    markerResolverViolations(code)
                }.filterValues { it.isNotEmpty() }
        assertEquals(
            "ProMarker saa proActionAccess-kutsun tai saman funktion immutable resolver-arvon",
            emptyMap<String, List<String>>(),
            violations,
        )
        assertTrue(sources.values.any { markerCall.containsMatchIn(it) })
    }

    @Test
    fun `marker resolver check rejects literals mutable aliases unrelated functions and ad hoc pro checks`() {
        val valid =
            listOf(
                "fun Row() = ProMarker(access = proActionAccess(state, ready, feature))",
                "fun Row() { ProMarker(access = proActionAccess(state, ready, feature)) }",
                "fun Row() { val itemAccess = proActionAccess(state, ready, feature); Box { ProMarker(itemAccess) } }",
                "fun Row() { val itemAccess: ProActionAccess = proActionAccess(state, ready, feature); " +
                    "ProMarker(itemAccess) }",
                "fun Row() { val access = proActionAccess(state, ready, feature); " +
                    "Box { val access = ProActionAccess.Locked }; ProMarker(access) }",
                "fun ProMarker(access: ProActionAccess) { Text(label) }",
            )
        valid.forEach { assertTrue(it, markerResolverViolations(it).isEmpty()) }
        val invalid =
            listOf(
                "fun Row() { val access = proActionAccess(state, ready, feature); list.forEach { access -> ProMarker(access) } }",
                "fun Row() { ProMarker(ProActionAccess.Locked) }",
                "fun Row() { var itemAccess = proActionAccess(state, ready, feature); ProMarker(itemAccess) }",
                "fun Row(access: ProActionAccess) { ProMarker(access) }",
                "fun Other() { val access = proActionAccess(state, ready, feature) }; fun Row() { ProMarker(access) }",
                "fun Row() { val access = if (state.isPro) ProActionAccess.Allowed else ProActionAccess.Locked; " +
                    "ProMarker(access) }",
                "fun Row() { if (state.isPro) { ProMarker(proActionAccess(state, ready, feature)) } }",
                "fun Row() { ProMarker(proActionAccess(state, ready, feature).let { ProActionAccess.Locked }) }",
                "fun Row() { val access = proActionAccess(state, ready, feature).let { ProActionAccess.Locked }; " +
                    "ProMarker(access) }",
                "fun Row() { /* val access = proActionAccess(state, ready, feature) */ ProMarker(access) }",
                "fun Row() { val access = ProActionAccess.Locked; " +
                    "Box { val access = proActionAccess(state, ready, feature) }; ProMarker(access) }",
            )
        invalid.forEach { assertEquals(it, 1, markerResolverViolations(it).size) }
    }

    private fun markerResolverViolations(source: String): List<String> {
        val code = source.codeOnly()
        return markerCall
            .findAll(code)
            .filterNot { call ->
                val prefix = enclosingFunctionPrefix(code, call.range.first) ?: return@filterNot false
                val arguments =
                    callArguments(code, call.range.last)
                        .removePrefix("(")
                        .replaceFirst(Regex("""^\s*access\s*=\s*"""), "")
                        .trimStart()
                if (Regex("""\.\s*isPro\b""").containsMatchIn(prefix)) return@filterNot false
                if (isResolverExpression(arguments)) return@filterNot true
                val name = Regex("""^(\w+)\s*(?:,|$)""").find(arguments)?.groupValues?.get(1) ?: return@filterNot false
                val assignment = visibleAssignment(prefix, name) ?: return@filterNot false
                assignment.groupValues[1] == "val" &&
                    isResolverExpression(
                        prefix.substring(assignment.range.last + 1),
                        allowFollowingStatements = true,
                    )
            }.map { call -> callArguments(code, call.range.last).removePrefix("(").trim() }
            .toList()
    }

    private fun visibleAssignment(
        prefix: String,
        name: String,
    ): MatchResult? {
        val scopes = mutableListOf<MatchResult?>(null)
        val declarations = Regex("""[{}]|\b(val|var)\s+${Regex.escape(name)}(?:\s*:\s*ProActionAccess)?\s*=\s*""")
        declarations.findAll(prefix).forEach { token ->
            when (token.value) {
                "{" -> {
                    val parameters = Regex("""^\s*([\w\s,:?.]+)\s*->""").find(prefix.substring(token.range.last + 1))
                    val shadows =
                        parameters
                            ?.groupValues
                            ?.get(1)
                            ?.split(',')
                            ?.any { it.substringBefore(':').trim() == name } ==
                            true
                    scopes.add(if (shadows) token else null)
                }

                "}" -> {
                    scopes.removeAt(scopes.lastIndex)
                }

                else -> {
                    scopes[scopes.lastIndex] = token
                }
            }
        }
        return scopes.lastOrNull { it != null }
    }

    /** Vain sama funktio kelpaa: toisen rivin resolver-arvo ei saa hyväksyä paikallista oikotietä. */
    private fun enclosingFunctionPrefix(
        code: String,
        callIndex: Int,
    ): String? =
        Regex("""\bfun\s+[\w.]+\s*\(""")
            .findAll(code)
            .mapNotNull { declaration ->
                val parametersEnd = declaration.range.last + callArguments(code, declaration.range.last).length
                val bodyToken =
                    (parametersEnd + 1 until code.length).firstOrNull { !code[it].isWhitespace() }
                        ?: return@mapNotNull null
                if (code[bodyToken] == '=' && bodyToken < callIndex) {
                    val expression = code.substring(bodyToken + 1, callIndex)
                    if (Regex(
                            """(?m)^\s*(?:(?:private|internal|public)\s+)?(?:fun|class|object|val|var)\s+""",
                        ).containsMatchIn(expression)
                    ) {
                        return@mapNotNull null
                    }
                    return@mapNotNull bodyToken to expression
                }
                val bodyStart = code.indexOf('{', parametersEnd)
                if (bodyStart < 0 || bodyStart > callIndex) return@mapNotNull null
                if (Regex(
                        """\bfun\b""",
                    ).containsMatchIn(code.substring(parametersEnd, bodyStart))
                ) {
                    return@mapNotNull null
                }
                val body = trailingBlock(code, parametersEnd)
                if (callIndex >= bodyStart + body.length) return@mapNotNull null
                bodyStart to code.substring(bodyStart, callIndex)
            }.maxByOrNull { it.first }
            ?.second

    private fun isResolverExpression(
        arguments: String,
        allowFollowingStatements: Boolean = false,
    ): Boolean {
        if (!arguments.startsWith("proActionAccess(")) return false
        val open = arguments.indexOf('(')
        val end = open + callArguments(arguments, open).length + 1
        val remaining = arguments.substring(end.coerceAtMost(arguments.length)).trimStart()
        if (remaining.isEmpty() || remaining.startsWith(',')) return true
        if (!allowFollowingStatements || remaining.startsWith('.') || remaining.startsWith('?')) return false
        return remaining.startsWith(';') || arguments.substring(end).contains('\n')
    }

    private fun assertOnlyAllowed(
        pattern: Regex,
        allowed: Map<String, Int>,
        hint: String,
        sources: Map<String, String> = screenSources(),
    ) {
        val actual =
            sources
                .mapValues { (_, text) -> pattern.findAll(text).count() }
                .filterValues { it > 0 }
        assertEquals(hint, allowed, actual)
    }

    /** Kutsua seuraava sisältölohko `{ … }`, eli sheetin sisältö. */
    private fun trailingBlock(
        text: String,
        fromIndex: Int,
    ): String {
        val open = text.indexOf('{', fromIndex)
        if (open < 0) return ""
        var depth = 0
        for (index in open until text.length) {
            when (text[index]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return text.substring(open, index)
            }
        }
        return text.substring(open)
    }

    /** Otsikko suoraan sisällössä tai saman tiedoston apufunktiossa, jota sisältö kutsuu. */
    private fun hasSheetTitle(
        fileText: String,
        block: String,
    ): Boolean {
        val ownContent = withoutNestedModals(block)
        if (ownContent.containsTitle()) return true
        return Regex("""\b([A-Z]\w+)\(""").findAll(ownContent).any { call ->
            val declaration =
                Regex("""fun ${call.groupValues[1]}\(""").findAll(fileText).singleOrNull() ?: return@any false
            val bodyStart = declaration.range.last + callArguments(fileText, declaration.range.last).length
            val nextDeclaration = Regex("""(?m)^[ \t]*(?:\w+[ \t]+)*fun[ \t]+""").find(fileText, bodyStart)
            val body = trailingBlock(fileText.substring(bodyStart, nextDeclaration?.range?.first ?: fileText.length), 0)
            withoutNestedModals(body).containsTitle()
        }
    }

    private fun withoutNestedModals(block: String): String =
        buildString {
            var end = 0
            sheetCall.findAll(block).forEach { call ->
                if (call.range.first >= end) {
                    append(block, end, call.range.first)
                    val argumentsEnd = call.range.last + callArguments(block, call.range.last).length
                    end = argumentsEnd + 1
                    val nextToken = (end until block.length).firstOrNull { !block[it].isWhitespace() }
                    if (nextToken != null && block[nextToken] == '{') {
                        end = nextToken + trailingBlock(block, nextToken).length + 1
                    }
                }
            }
            append(block, end.coerceAtMost(block.length), block.length)
        }

    private fun topLevelArguments(arguments: String): List<String> =
        buildList {
            val content = arguments.removePrefix("(")
            var depth = 0
            var start = 0
            content.forEachIndexed { index, token ->
                when (token) {
                    '(', '{', '[' -> {
                        depth++
                    }

                    ')', '}', ']' -> {
                        depth--
                    }

                    ',' -> {
                        if (depth == 0) {
                            add(content.substring(start, index).trim())
                            start = index + 1
                        }
                    }
                }
            }
            add(content.substring(start).trim())
        }

    private fun hasSharedSheetSurface(arguments: String): Boolean =
        topLevelArguments(
            arguments,
        ).any { it.matches(Regex("""containerColor\s*=\s*MaterialTheme\.colorScheme\.surface""")) }

    private fun String.containsTitle(): Boolean = titleCall.containsMatchIn(this)

    /** Kutsun argumentit avaavasta sulkeesta vastaavaan sulkevaan asti. */
    private fun callArguments(
        text: String,
        openParenIndex: Int,
    ): String {
        var depth = 0
        for (index in openParenIndex until text.length) {
            when (text[index]) {
                '(' -> depth++
                ')' -> if (--depth == 0) return text.substring(openParenIndex, index)
            }
        }
        return text.substring(openParenIndex)
    }

    private fun screenSources(): Map<String, String> = sourcesUnder(SCREENS)

    private fun componentSources(): Map<String, String> = sourcesUnder(COMPONENTS)

    private fun sourcesUnder(relativeRoot: String): Map<String, String> {
        val root = ProjectSourceFiles.file(relativeRoot)
        return Files.walk(root).use { paths ->
            paths
                .filter { it.toString().endsWith(".kt") }
                .toList()
                .associate { path: Path ->
                    root.relativize(path).toString().replace('\\', '/') to ProjectSourceFiles.read(path)
                }
        }
    }

    private companion object {
        const val SCREENS = "app/src/main/java/com/finnvek/knittools/ui/screens"
        const val COMPONENTS = "app/src/main/java/com/finnvek/knittools/ui/components"

        /** Varsinainen kutsu, ei esim. `SheetTitleText(` tai `.SheetTitle(`. */
        val titleCall = Regex("""(?<![\w.])(SheetTitle|FormSheet)\(""")

        val sheetCall = Regex("""(?<![\w.])ModalBottomSheet\s*\(""")
        val markerCall = Regex("""(?<![\w.])(?<!fun )ProMarker\(""")
    }
}

private const val RAW_QUOTE = "\"\"\""

/**
 * Lähdekoodi ilman kommentteja ja merkkijonoja; merkkijonot jäävät tyhjiksi, jotta rakenne säilyy.
 * Lohkokommentit lasketaan sisäkkäin kuten Kotlinissa: säännöllinen lauseke pysähtyi ensimmäiseen
 * sulkeutumiseen ja jätti ulomman kommentin loppuosan koodiksi.
 */
@Suppress("CyclomaticComplexMethod", "NestedBlockDepth")
internal fun String.codeOnly(): String {
    val code = StringBuilder(length)
    var index = 0
    while (index < length) {
        index =
            when {
                this[index] == '"' || this[index] == '\'' -> {
                    code.append(this[index]).append(this[index])
                    literalEnd(index)
                }

                startsWith("//", index) -> {
                    indexOf('\n', index).let { end -> if (end < 0) length else end }
                }

                startsWith("/*", index) -> {
                    code.append(' ')
                    var depth = 0
                    var end = index
                    while (end < length) {
                        when {
                            startsWith("/*", end) -> {
                                depth++
                                end += 2
                            }

                            startsWith("*/", end) -> {
                                depth--
                                end += 2
                                if (depth == 0) break
                            }

                            else -> {
                                end++
                            }
                        }
                    }
                    end
                }

                else -> {
                    code.append(this[index])
                    index + 1
                }
            }
    }
    return code.toString()
}

private fun String.literalEnd(start: Int): Int {
    val delimiter = if (startsWith(RAW_QUOTE, start)) RAW_QUOTE else this[start].toString()
    var i = start + delimiter.length
    while (i < length) {
        when {
            startsWith(delimiter, i) -> {
                return i + delimiter.length
            }

            delimiter != RAW_QUOTE && this[i] == '\\' -> {
                i += 2
            }

            this[start] == '"' && this[i] == '$' && getOrNull(i + 1) == '{' -> {
                i = interpolationEnd(i + 2)
            }

            else -> {
                i++
            }
        }
    }
    return length
}

private fun String.interpolationEnd(start: Int): Int {
    var i = start
    var depth = 1
    while (i < length && depth > 0) {
        when (this[i]) {
            '"', '\'' -> {
                i = literalEnd(i)
                continue
            }

            '{' -> {
                depth++
            }

            '}' -> {
                depth--
            }
        }
        i++
    }
    return i
}
