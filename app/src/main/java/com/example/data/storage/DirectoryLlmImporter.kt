package com.example.data.storage

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.model.SavedParty
import com.example.data.model.SavedTransporter
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.zip.Inflater
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

enum class DirectoryImportTarget(val label: String) {
    AUTO("Auto-Detect"),
    TRANSPORTS_ONLY("Transports"),
    PARTIES_ONLY("Billing Parties")
}

data class ParsedDirectoryResult(
    val detectedFormat: String,
    val transportNames: List<String>,
    val parties: List<SavedParty>,
    val skippedCount: Int = 0
) {
    val totalCount: Int get() = transportNames.size + parties.size
}

private enum class SectionKind { NONE, TRANSPORT, PARTY }

object DirectoryLlmImporter {

    private const val MAX_FILE_BYTES = 12 * 1024 * 1024 // 12 MB safety bound

    private val TRANSPORT_KEYS = setOf(
        "transport", "transports", "transporter", "transporters", "transport_name",
        "transportname", "transport_names", "logistics", "carrier", "carriers",
        "roadways", "trucking", "fleet", "lorry", "courier", "couriers"
    )

    private val PARTY_KEYS = setOf(
        "party", "parties", "billing_party", "billing_parties", "billingparty",
        "billingparties", "customer", "customers", "customer_name", "customername",
        "client", "clients", "buyer", "buyers", "consignee", "consignees",
        "dealer", "dealers", "receiver", "receivers", "firm", "firms", "shop", "shops"
    )

    private val NAME_KEYS = setOf(
        "name", "title", "displayname", "display_name", "label", "company",
        "firm", "firmname", "business", "entity", "value"
    )

    private val PHONE_KEYS = setOf("phone", "mobile", "contact", "tel", "telephone", "whatsapp", "mob")
    private val CITY_KEYS = setOf("city", "town", "mandi", "location", "place", "state", "address", "area")
    private val TYPE_KEYS = setOf("type", "category", "kind", "role", "group", "section")

    private val TRANSPORT_KEYWORDS = listOf(
        "transport", "roadways", "logistics", "freight", "cargo", "carriers", "carrier",
        "parcel", "tempo", "travels", "express", "lines", "courier", "movers", "fleet",
        "traders lines", "gtc", "tci", "vrl", "dhl", "bluedart", "gati", "safexpress"
    )

    private val NOISE_EXACT = setOf(
        "name", "names", "title", "list", "items", "data", "rows", "table", "summary",
        "total", "totals", "sr", "sr no", "sr. no", "sno", "s.no", "no", "id", "index",
        "transport", "transports", "transporter", "transporters", "transport name",
        "party", "parties", "billing party", "billing parties", "customer", "customers",
        "customer name", "party name", "city", "phone", "mobile", "notes", "remarks",
        "type", "category", "none", "n/a", "na", "null", "undefined", "example", "sample"
    )

    private val CONVERSATIONAL_PREFIXES = listOf(
        "here is ", "here's ", "here are ", "sure,", "sure!", "certainly", "of course",
        "below is ", "following is ", "i have ", "i've ", "let me know", "feel free",
        "hope this", "please find", "you can ", "note:", "tip:", "disclaimer:", "source:"
    )

    private val INLINE_TRANSPORT_REGEX = Regex(
        pattern = "^(?:transport(?:er)?(?:\\s+name)?|carrier|logistics)\\s*[:\\-–—]\\s*(.+)$",
        option = RegexOption.IGNORE_CASE
    )
    private val INLINE_PARTY_REGEX = Regex(
        pattern = "^(?:billing\\s*party|party(?:\\s+name)?|customer(?:\\s+name)?|client|buyer)\\s*[:\\-–—]\\s*(.+)$",
        option = RegexOption.IGNORE_CASE
    )
    private val PHONE_REGEX = Regex("(?:\\+?91[\\s-]?)?[6-9]\\d{9}|\\d{7,12}")
    private val CITATION_REGEX = Regex("\\s*\\[\\d+(?:\\s*,\\s*\\d+)*]\\s*")
    private val LEADING_MARKER_REGEX = Regex("^(?:\\d{1,4}[.)]|\\(\\d{1,4}\\)|[a-zA-Z][.)]|[-*•▪▸►–—]+|\\[[ xX]?])\\s+")

    fun extractTextFromUri(context: Context, uri: Uri): Result<Pair<String, String>> {
        return runCatching {
            val resolver = context.contentResolver
            var displayName = "imported_file"
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        displayName = cursor.getString(idx)?.takeIf { it.isNotBlank() } ?: displayName
                    }
                }
            }
            val mime = resolver.getType(uri)?.lowercase().orEmpty()
            val bytes = resolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_FILE_BYTES) {
                        throw IllegalArgumentException("File is larger than 12 MB limit.")
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            } ?: throw IllegalStateException("Could not open selected file.")

            val ext = resolveExtension(displayName, mime, bytes)
            val extracted = when (ext) {
                "docx" -> extractDocxText(bytes)
                "xlsx" -> extractXlsxText(bytes)
                "odt", "ods" -> extractOpenDocumentText(bytes)
                "pdf" -> extractPdfText(bytes)
                "rtf" -> stripRtfToText(decodeBytes(bytes))
                "html", "htm" -> stripHtmlToText(decodeBytes(bytes))
                else -> decodeBytes(bytes)
            }
            displayName to extracted
        }
    }

    fun parseText(
        rawText: String,
        fileExtension: String = "",
        target: DirectoryImportTarget = DirectoryImportTarget.AUTO
    ): ParsedDirectoryResult {
        val ext = fileExtension.trim().lowercase().removePrefix(".")
        val trimmed = rawText.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) {
            return ParsedDirectoryResult("Empty", emptyList(), emptyList(), 0)
        }

        val normalizedInput = when {
            ext == "rtf" || trimmed.startsWith("{\\rtf", ignoreCase = true) -> stripRtfToText(trimmed)
            ext == "html" || ext == "htm" || looksLikeHtml(trimmed) -> stripHtmlToText(trimmed)
            else -> trimmed
        }.trim()

        val transports = LinkedHashMap<String, String>()
        val parties = LinkedHashMap<String, SavedParty>()
        var skipped = 0

        fun addTransport(raw: String) {
            val clean = cleanEntityName(raw) ?: run { skipped++; return }
            val key = SavedTransporter.normalize(clean)
            transports.putIfAbsent(key, clean)
        }

        fun addParty(rawName: String, phone: String = "", city: String = "") {
            val clean = cleanEntityName(rawName) ?: run { skipped++; return }
            val key = SavedParty.normalize(clean)
            val cleanPhone = phone.trim().take(15)
            val cleanCity = city.trim().take(48)
            val existing = parties[key]
            if (existing == null) {
                parties[key] = SavedParty(
                    normalizedKey = key,
                    displayName = clean,
                    phone = cleanPhone,
                    city = cleanCity
                )
            } else if (cleanPhone.isNotEmpty() || cleanCity.isNotEmpty()) {
                parties[key] = existing.copy(
                    phone = existing.phone.ifBlank { cleanPhone },
                    city = existing.city.ifBlank { cleanCity }
                )
            }
        }

        fun routeEntity(
            name: String,
            section: SectionKind,
            phone: String = "",
            city: String = "",
            explicitHint: SectionKind = SectionKind.NONE
        ) {
            val resolved = when (target) {
                DirectoryImportTarget.TRANSPORTS_ONLY -> SectionKind.TRANSPORT
                DirectoryImportTarget.PARTIES_ONLY -> SectionKind.PARTY
                DirectoryImportTarget.AUTO -> when {
                    explicitHint != SectionKind.NONE -> explicitHint
                    section != SectionKind.NONE -> section
                    looksLikeTransportName(name) -> SectionKind.TRANSPORT
                    else -> SectionKind.PARTY
                }
            }
            if (resolved == SectionKind.TRANSPORT) {
                addTransport(name)
            } else {
                addParty(name, phone = phone, city = city)
            }
        }

        // 1. Extract code-fenced blocks if an LLM included conversational markdown + fenced payload
        val fencedBlocks = extractFencedBlocks(normalizedInput)
        val candidatePayloads = if (fencedBlocks.isNotEmpty()) fencedBlocks else listOf(normalizedInput)

        // 2. Try JSON / JSONL / NDJSON
        if (ext == "json" || ext == "jsonl" || ext == "ndjson" || candidatePayloads.any { looksLikeJson(it) }) {
            var jsonMatched = false
            for (block in candidatePayloads) {
                if (tryParseJsonPayload(block, ::routeEntity, ::addTransport, ::addParty)) {
                    jsonMatched = true
                }
            }
            if (jsonMatched && (transports.isNotEmpty() || parties.isNotEmpty())) {
                return ParsedDirectoryResult(
                    detectedFormat = if (ext == "jsonl" || ext == "ndjson") "JSONL" else "JSON",
                    transportNames = transports.values.toList(),
                    parties = parties.values.toList(),
                    skippedCount = skipped
                )
            }
        }

        // 3. Try XML
        if (ext == "xml" || (normalizedInput.startsWith("<") && normalizedInput.contains("</"))) {
            if (tryParseXml(normalizedInput, ::routeEntity)) {
                if (transports.isNotEmpty() || parties.isNotEmpty()) {
                    return ParsedDirectoryResult(
                        detectedFormat = "XML",
                        transportNames = transports.values.toList(),
                        parties = parties.values.toList(),
                        skippedCount = skipped
                    )
                }
            }
        }

        // 4. Try Markdown Pipe Tables or CSV/TSV
        val textToScan = if (fencedBlocks.isNotEmpty()) {
            fencedBlocks.joinToString("\n")
        } else {
            stripFenceMarkers(normalizedInput)
        }
        val lines = textToScan.lines()
        val tableDetected = tryParseDelimitedOrMarkdownTable(
            lines = lines,
            ext = ext,
            target = target,
            routeEntity = ::routeEntity,
            addTransport = ::addTransport,
            addParty = ::addParty
        )
        if (tableDetected && (transports.isNotEmpty() || parties.isNotEmpty())) {
            val fmt = when {
                ext == "tsv" -> "TSV"
                ext == "csv" -> "CSV"
                lines.any { it.trim().startsWith("|") } -> "Markdown Table"
                else -> "CSV / Spreadsheet"
            }
            return ParsedDirectoryResult(
                detectedFormat = fmt,
                transportNames = transports.values.toList(),
                parties = parties.values.toList(),
                skippedCount = skipped
            )
        }

        // 5. Try YAML / Key-Value / LLM Markdown & Plain Text Lists
        var currentSection = SectionKind.NONE
        var sawYamlList = false
        var yamlCurrentItemName = ""
        var yamlCurrentPhone = ""
        var yamlCurrentCity = ""
        var yamlCurrentType = SectionKind.NONE

        fun flushYamlItem() {
            if (yamlCurrentItemName.isNotBlank()) {
                routeEntity(
                    name = yamlCurrentItemName,
                    section = currentSection,
                    phone = yamlCurrentPhone,
                    city = yamlCurrentCity,
                    explicitHint = yamlCurrentType
                )
            }
            yamlCurrentItemName = ""
            yamlCurrentPhone = ""
            yamlCurrentCity = ""
            yamlCurrentType = SectionKind.NONE
        }

        for (rawLine in lines) {
            val cleanedLine = rawLine.replace(CITATION_REGEX, " ").trim()
            if (cleanedLine.isEmpty()) continue
            if (isDividerOrFence(cleanedLine)) continue

            val sectionHeader = detectSectionHeader(cleanedLine)
            if (sectionHeader != null) {
                flushYamlItem()
                currentSection = sectionHeader
                continue
            }

            if (isConversationalNoise(cleanedLine)) {
                skipped++
                continue
            }

            // YAML multi-field item support: "- name: X" followed by "  city: Y" / "  phone: Z"
            val yamlSubField = parseYamlSubField(cleanedLine)
            if (yamlSubField != null && (yamlCurrentItemName.isNotBlank() || cleanedLine.startsWith("-"))) {
                sawYamlList = true
                val (k, v, isDashStart) = yamlSubField
                if (isDashStart) {
                    flushYamlItem()
                }
                when {
                    k in NAME_KEYS -> yamlCurrentItemName = v
                    k in TRANSPORT_KEYS -> {
                        yamlCurrentItemName = v
                        yamlCurrentType = SectionKind.TRANSPORT
                    }
                    k in PARTY_KEYS -> {
                        yamlCurrentItemName = v
                        yamlCurrentType = SectionKind.PARTY
                    }
                    k in PHONE_KEYS -> yamlCurrentPhone = v
                    k in CITY_KEYS -> yamlCurrentCity = v
                    k in TYPE_KEYS -> yamlCurrentType = classifyTypeLabel(v)
                }
                continue
            } else {
                flushYamlItem()
            }

            // Inline "Transport: VRL Logistics" or "Party: Sharma Traders"
            INLINE_TRANSPORT_REGEX.matchEntire(stripMarkdownDecorations(cleanedLine))?.let { m ->
                parseNameMetadataAndRoute(m.groupValues[1], SectionKind.TRANSPORT, target, ::routeEntity)
                continue
            }
            INLINE_PARTY_REGEX.matchEntire(stripMarkdownDecorations(cleanedLine))?.let { m ->
                parseNameMetadataAndRoute(m.groupValues[1], SectionKind.PARTY, target, ::routeEntity)
                continue
            }

            // General bullet/numbered/plain line from ChatGPT, Gemini, Claude, Copilot, Perplexity, etc.
            val stripped = stripListDecorations(cleanedLine)
            if (stripped.isBlank() || isConversationalNoise(stripped)) {
                skipped++
                continue
            }

            // Split comma/semicolon-only single line if user pasted "VRL Transport, TCI Freight, Patel Roadways"
            val commaTokens = splitInlineCommaListIfAppropriate(stripped)
            if (commaTokens != null) {
                for (tok in commaTokens) {
                    parseNameMetadataAndRoute(tok, currentSection, target, ::routeEntity)
                }
            } else {
                parseNameMetadataAndRoute(stripped, currentSection, target, ::routeEntity)
            }
        }
        flushYamlItem()

        val fmt = when {
            ext == "yaml" || ext == "yml" || sawYamlList -> "YAML"
            ext == "md" || ext == "markdown" -> "Markdown / LLM Text"
            ext == "pdf" -> "PDF Document"
            ext == "docx" -> "Word (.docx)"
            ext == "xlsx" -> "Excel (.xlsx)"
            ext == "odt" || ext == "ods" -> "OpenDocument"
            ext == "html" || ext == "htm" -> "HTML"
            ext == "rtf" -> "RTF"
            else -> "Text / LLM Output"
        }

        return ParsedDirectoryResult(
            detectedFormat = fmt,
            transportNames = transports.values.toList(),
            parties = parties.values.toList(),
            skippedCount = skipped
        )
    }

    private fun resolveExtension(displayName: String, mime: String, bytes: ByteArray): String {
        val fromName = displayName.substringAfterLast('.', "").lowercase()
        if (fromName.isNotBlank() && fromName != displayName.lowercase()) return fromName
        return when {
            mime.contains("wordprocessingml") -> "docx"
            mime.contains("spreadsheetml") -> "xlsx"
            mime.contains("opendocument.text") -> "odt"
            mime.contains("opendocument.spreadsheet") -> "ods"
            mime.contains("pdf") -> "pdf"
            mime.contains("json") -> "json"
            mime.contains("csv") -> "csv"
            mime.contains("tab-separated") -> "tsv"
            mime.contains("yaml") -> "yaml"
            mime.contains("html") -> "html"
            mime.contains("xml") -> "xml"
            mime.contains("rtf") -> "rtf"
            mime.contains("markdown") -> "md"
            bytes.size >= 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() -> "pdf"
            bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() -> "docx"
            else -> "txt"
        }
    }

    private fun decodeBytes(bytes: ByteArray): String {
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, StandardCharsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, StandardCharsets.UTF_16BE)
        }
        return String(bytes, StandardCharsets.UTF_8).removePrefix("\uFEFF")
    }

    // ---- JSON / JSONL / NDJSON (Pure Kotlin Recursive Parser) ----

    private fun looksLikeJson(text: String): Boolean {
        val t = text.trim()
        return t.startsWith("{") || t.startsWith("[")
    }

    private fun tryParseJsonPayload(
        raw: String,
        routeEntity: (String, SectionKind, String, String, SectionKind) -> Unit,
        addTransport: (String) -> Unit,
        addParty: (String, String, String) -> Unit
    ): Boolean {
        val t = raw.trim()
        if (t.isEmpty()) return false
        val root = parseJsonLenient(t)
        if (root != null) {
            when (root) {
                is List<*> -> {
                    parseJsonList(root, SectionKind.NONE, routeEntity, addTransport, addParty)
                    return true
                }
                is Map<*, *> -> {
                    @Suppress("UNCHECKED_CAST")
                    parseJsonMapRoot(root as Map<String, Any?>, SectionKind.NONE, routeEntity, addTransport, addParty)
                    return true
                }
            }
        }
        // Try JSONL / NDJSON line by line
        var anyLineParsed = false
        for (line in t.lines()) {
            val lt = line.trim()
            if (lt.startsWith("{") && lt.endsWith("}")) {
                val obj = parseJsonLenient(lt) as? Map<*, *>
                if (obj != null) {
                    @Suppress("UNCHECKED_CAST")
                    parseJsonMapRoot(obj as Map<String, Any?>, SectionKind.NONE, routeEntity, addTransport, addParty)
                    anyLineParsed = true
                }
            }
        }
        return anyLineParsed
    }

    private fun parseJsonMapRoot(
        obj: Map<String, Any?>,
        inheritedSection: SectionKind,
        routeEntity: (String, SectionKind, String, String, SectionKind) -> Unit,
        addTransport: (String) -> Unit,
        addParty: (String, String, String) -> Unit
    ) {
        val hasDirectName = obj.keys.any { key ->
            val kl = key.lowercase()
            kl in NAME_KEYS || kl in TRANSPORT_KEYS || kl in PARTY_KEYS
        }
        val hasNestedContainers = obj.values.any { it is List<*> || it is Map<*, *> }
        if (hasDirectName && !hasNestedContainers) {
            extractFromJsonEntity(obj, inheritedSection, routeEntity)
            return
        }

        for ((key, value) in obj) {
            val kl = key.lowercase().trim()
            val childSection = when {
                kl in TRANSPORT_KEYS -> SectionKind.TRANSPORT
                kl in PARTY_KEYS -> SectionKind.PARTY
                else -> inheritedSection
            }
            when (value) {
                is List<*> -> parseJsonList(value, childSection, routeEntity, addTransport, addParty)
                is Map<*, *> -> {
                    @Suppress("UNCHECKED_CAST")
                    parseJsonMapRoot(value as Map<String, Any?>, childSection, routeEntity, addTransport, addParty)
                }
                is String -> {
                    if (kl in TRANSPORT_KEYS) addTransport(value)
                    else if (kl in PARTY_KEYS) addParty(value, "", "")
                }
            }
        }
        if (hasDirectName && hasNestedContainers) {
            extractFromJsonEntity(obj, inheritedSection, routeEntity)
        }
    }

    private fun parseJsonList(
        arr: List<*>,
        section: SectionKind,
        routeEntity: (String, SectionKind, String, String, SectionKind) -> Unit,
        addTransport: (String) -> Unit,
        addParty: (String, String, String) -> Unit
    ) {
        for (item in arr) {
            when (item) {
                is String -> routeEntity(item, section, "", "", SectionKind.NONE)
                is Map<*, *> -> {
                    @Suppress("UNCHECKED_CAST")
                    extractFromJsonEntity(item as Map<String, Any?>, section, routeEntity)
                }
                is List<*> -> {
                    val first = item.getOrNull(0)?.toString().orEmpty()
                    val second = item.getOrNull(1)?.toString().orEmpty()
                    val third = item.getOrNull(2)?.toString().orEmpty()
                    if (first.isNotBlank()) {
                        routeEntity(first, section, second, third, SectionKind.NONE)
                    }
                }
            }
        }
    }

    private fun extractFromJsonEntity(
        obj: Map<String, Any?>,
        section: SectionKind,
        routeEntity: (String, SectionKind, String, String, SectionKind) -> Unit
    ) {
        var phone = ""
        var city = ""
        var typeHint = SectionKind.NONE
        var genericName = ""
        var explicitTransport = ""
        var explicitParty = ""

        for ((k, rawVal) in obj) {
            if (rawVal == null || rawVal is List<*> || rawVal is Map<*, *>) continue
            val kl = k.lowercase().trim()
            val value = rawVal.toString().trim()
            if (value.isEmpty() || value == "null") continue

            when {
                kl in PHONE_KEYS -> phone = value
                kl in CITY_KEYS -> city = value
                kl in TYPE_KEYS -> typeHint = classifyTypeLabel(value)
                kl in TRANSPORT_KEYS -> explicitTransport = value
                kl in PARTY_KEYS -> explicitParty = value
                kl in NAME_KEYS && genericName.isEmpty() -> genericName = value
            }
        }

        if (explicitTransport.isNotBlank()) {
            routeEntity(explicitTransport, SectionKind.TRANSPORT, "", "", SectionKind.TRANSPORT)
        }
        if (explicitParty.isNotBlank()) {
            routeEntity(explicitParty, SectionKind.PARTY, phone, city, SectionKind.PARTY)
        }
        if (explicitTransport.isBlank() && explicitParty.isBlank() && genericName.isNotBlank()) {
            routeEntity(genericName, section, phone, city, typeHint)
        }
    }

    private fun parseJsonLenient(input: String): Any? {
        var pos = 0
        val len = input.length

        fun skipWs() {
            while (pos < len && input[pos].isWhitespace()) pos++
        }

        fun parseString(): String? {
            if (pos >= len || input[pos] != '"') return null
            pos++
            val sb = StringBuilder()
            while (pos < len) {
                val ch = input[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= len) return null
                        when (val esc = input[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 <= len) {
                                    val hex = input.substring(pos, pos + 4).toIntOrNull(16)
                                    if (hex != null) sb.append(hex.toChar())
                                    pos += 4
                                }
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            return null
        }

        fun parseValue(): Any? {
            skipWs()
            if (pos >= len) return null
            return when (input[pos]) {
                '{' -> {
                    pos++
                    val map = LinkedHashMap<String, Any?>()
                    skipWs()
                    if (pos < len && input[pos] == '}') { pos++; return map }
                    while (pos < len) {
                        skipWs()
                        if (pos < len && input[pos] == '}') { pos++; return map } // trailing comma support
                        val key = parseString() ?: return null
                        skipWs()
                        if (pos >= len || input[pos] != ':') return null
                        pos++
                        val value = parseValue()
                        map[key] = value
                        skipWs()
                        if (pos < len && input[pos] == ',') { pos++; continue }
                        if (pos < len && input[pos] == '}') { pos++; return map }
                        return null
                    }
                    null
                }
                '[' -> {
                    pos++
                    val list = ArrayList<Any?>()
                    skipWs()
                    if (pos < len && input[pos] == ']') { pos++; return list }
                    while (pos < len) {
                        skipWs()
                        if (pos < len && input[pos] == ']') { pos++; return list } // trailing comma support
                        list.add(parseValue())
                        skipWs()
                        if (pos < len && input[pos] == ',') { pos++; continue }
                        if (pos < len && input[pos] == ']') { pos++; return list }
                        return null
                    }
                    null
                }
                '"' -> parseString()
                't' -> if (input.startsWith("true", pos)) { pos += 4; true } else null
                'f' -> if (input.startsWith("false", pos)) { pos += 5; false } else null
                'n' -> if (input.startsWith("null", pos)) { pos += 4; null } else null
                else -> {
                    val start = pos
                    while (pos < len && (input[pos].isDigit() || input[pos] in "-+.eE")) pos++
                    if (pos == start) null else input.substring(start, pos)
                }
            }
        }

        val parsed = parseValue()
        skipWs()
        return if (parsed != null && pos == len) parsed else null
    }

    // ---- XML (XXE-Safe DOM Parser) ----

    private fun parseXmlDocument(xmlText: String) = runCatching {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { isXIncludeAware = false }
            runCatching { isExpandEntityReferences = false }
        }
        factory.newDocumentBuilder().parse(InputSource(StringReader(xmlText)))
    }.getOrNull()

    private fun tryParseXml(
        xmlText: String,
        routeEntity: (String, SectionKind, String, String, SectionKind) -> Unit
    ): Boolean {
        val doc = parseXmlDocument(xmlText) ?: return false
        var matchedAny = false

        fun walk(node: Node, inheritedSection: SectionKind) {
            if (node.nodeType != Node.ELEMENT_NODE) return
            val elem = node as Element
            val tag = elem.tagName.lowercase()
            val nextSection = when {
                tag in TRANSPORT_KEYS -> SectionKind.TRANSPORT
                tag in PARTY_KEYS -> SectionKind.PARTY
                else -> inheritedSection
            }

            val attrName = elem.getAttribute("name").trim()
            val attrCity = elem.getAttribute("city").trim()
            val attrPhone = elem.getAttribute("phone").trim()
            if (attrName.isNotEmpty()) {
                routeEntity(attrName, nextSection, attrPhone, attrCity, SectionKind.NONE)
                matchedAny = true
                return
            }

            val children = elem.childNodes
            val childElements = ArrayList<Element>()
            for (i in 0 until children.length) {
                val c = children.item(i)
                if (c.nodeType == Node.ELEMENT_NODE) childElements.add(c as Element)
            }

            if (childElements.isEmpty()) {
                val text = elem.textContent?.trim().orEmpty()
                if (text.isNotEmpty() && (tag in TRANSPORT_KEYS || tag in PARTY_KEYS || tag in NAME_KEYS || tag == "item")) {
                    routeEntity(text, nextSection, "", "", SectionKind.NONE)
                    matchedAny = true
                }
                return
            }

            val childTags = childElements.map { it.tagName.lowercase() }.toSet()
            val looksLikeEntityRecord = childTags.any { it in NAME_KEYS || it in CITY_KEYS || it in PHONE_KEYS || it in TYPE_KEYS }
            if (looksLikeEntityRecord) {
                var name = ""
                var phone = ""
                var city = ""
                var hint = SectionKind.NONE
                var handled = false
                for (ce in childElements) {
                    val ct = ce.tagName.lowercase()
                    val cv = ce.textContent?.trim().orEmpty()
                    if (cv.isEmpty()) continue
                    when {
                        ct in TRANSPORT_KEYS -> {
                            routeEntity(cv, SectionKind.TRANSPORT, "", "", SectionKind.TRANSPORT)
                            handled = true
                            matchedAny = true
                        }
                        ct in PARTY_KEYS -> {
                            name = cv
                            hint = SectionKind.PARTY
                        }
                        ct in NAME_KEYS && name.isEmpty() -> name = cv
                        ct in PHONE_KEYS -> phone = cv
                        ct in CITY_KEYS -> city = cv
                        ct in TYPE_KEYS -> hint = classifyTypeLabel(cv)
                    }
                }
                if (name.isNotEmpty()) {
                    routeEntity(name, nextSection, phone, city, hint)
                    matchedAny = true
                    handled = true
                }
                if (handled) return
            }

            for (ce in childElements) {
                walk(ce, nextSection)
            }
        }

        walk(doc.documentElement, SectionKind.NONE)
        return matchedAny
    }

    // ---- CSV / TSV / Markdown Pipe Tables ----

    private fun tryParseDelimitedOrMarkdownTable(
        lines: List<String>,
        ext: String,
        target: DirectoryImportTarget,
        routeEntity: (String, SectionKind, String, String, SectionKind) -> Unit,
        addTransport: (String) -> Unit,
        addParty: (String, String, String) -> Unit
    ): Boolean {
        val nonEmpty = lines.map { it.trim() }.filter { it.isNotEmpty() && !isDividerOrFence(it) }
        if (nonEmpty.isEmpty()) return false

        val isPipeTable = nonEmpty.count { it.startsWith("|") && it.count { ch -> ch == '|' } >= 2 } >= 2
        val delimiter: Char? = when {
            isPipeTable -> '|'
            ext == "tsv" || nonEmpty.count { it.contains('\t') } >= 1 -> '\t'
            ext == "csv" -> ','
            nonEmpty.count { it.contains(',') } >= 2 && nonEmpty.all { !it.startsWith("#") } -> ','
            nonEmpty.count { it.contains(';') } >= 2 -> ';'
            else -> null
        }
        if (delimiter == null) return false

        val rows = nonEmpty.mapNotNull { line ->
            if (isPipeTable && isMarkdownSeparatorRow(line)) return@mapNotNull null
            val cells = if (delimiter == '|') {
                line.trim('|').split('|').map { stripMarkdownDecorations(it.trim()) }
            } else {
                splitDelimitedRow(line, delimiter).map { stripMarkdownDecorations(it.trim()) }
            }
            cells.takeIf { it.any { c -> c.isNotBlank() } }
        }
        if (rows.isEmpty()) return false

        // Inspect first row to see if it's a header row
        val header = rows.first()
        var transportCol = -1
        var partyCol = -1
        var nameCol = -1
        var cityCol = -1
        var phoneCol = -1
        var typeCol = -1

        header.forEachIndexed { idx, rawCell ->
            val cell = rawCell.lowercase().replace("_", " ").trim()
            when {
                cell in TRANSPORT_KEYS || cell.contains("transport") -> transportCol = idx
                cell in PARTY_KEYS || cell.contains("party") || cell.contains("customer") -> partyCol = idx
                cell in CITY_KEYS -> cityCol = idx
                cell in PHONE_KEYS -> phoneCol = idx
                cell in TYPE_KEYS -> typeCol = idx
                cell in NAME_KEYS -> nameCol = idx
            }
        }

        val hasHeader = transportCol >= 0 || partyCol >= 0 || nameCol >= 0 || cityCol >= 0 || phoneCol >= 0
        val dataRows = if (hasHeader) rows.drop(1) else rows
        if (dataRows.isEmpty()) return false

        for (row in dataRows) {
            val phone = if (phoneCol in row.indices) row[phoneCol] else ""
            val city = if (cityCol in row.indices) row[cityCol] else ""
            val typeHint = if (typeCol in row.indices) classifyTypeLabel(row[typeCol]) else SectionKind.NONE

            if (transportCol >= 0 || partyCol >= 0) {
                if (transportCol in row.indices && row[transportCol].isNotBlank()) {
                    if (target == DirectoryImportTarget.PARTIES_ONLY) {
                        addParty(row[transportCol], "", "")
                    } else {
                        addTransport(row[transportCol])
                    }
                }
                if (partyCol in row.indices && row[partyCol].isNotBlank()) {
                    if (target == DirectoryImportTarget.TRANSPORTS_ONLY) {
                        addTransport(row[partyCol])
                    } else {
                        addParty(row[partyCol], phone, city)
                    }
                }
            } else {
                val colIdx = when {
                    nameCol in row.indices -> nameCol
                    row.size >= 2 && row[0].all { it.isDigit() } -> 1 // Skip Sr.No column
                    else -> 0
                }
                val primary = row.getOrNull(colIdx).orEmpty()
                if (primary.isNotBlank()) {
                    val rowPhone = phone.ifBlank { row.firstOrNull { PHONE_REGEX.matches(it.trim()) }.orEmpty() }
                    val rowCity = city.ifBlank {
                        row.getOrNull(colIdx + 1)
                            ?.takeIf { !PHONE_REGEX.matches(it.trim()) && it.length in 2..30 }
                            .orEmpty()
                    }
                    routeEntity(primary, SectionKind.NONE, rowPhone, rowCity, typeHint)
                }
            }
        }
        return true
    }

    private fun splitDelimitedRow(line: String, delimiter: Char): List<String> {
        val result = ArrayList<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == delimiter && !inQuotes -> {
                    result.add(current.toString())
                    current.clear()
                }
                else -> current.append(ch)
            }
            i++
        }
        result.add(current.toString())
        return result
    }

    // ---- Office & PDF Extraction (Offline, Zero External Deps) ----

    private fun extractDocxText(bytes: ByteArray): String {
        val docXml = readZipEntryText(bytes, "word/document.xml")
            ?: throw IllegalArgumentException("Invalid .docx file.")
        val doc = parseXmlDocument(docXml) ?: throw IllegalArgumentException("Unreadable .docx document.")
        val sb = StringBuilder()

        fun walk(node: Node, insideCell: Boolean) {
            when (node.nodeType) {
                Node.TEXT_NODE -> sb.append(node.nodeValue.orEmpty())
                Node.ELEMENT_NODE -> {
                    val elem = node as Element
                    val name = elem.tagName
                    when (name) {
                        "w:tab" -> sb.append('\t')
                        "w:br" -> sb.append('\n')
                        else -> {
                            val isCell = insideCell || name == "w:tc"
                            val children = elem.childNodes
                            for (i in 0 until children.length) {
                                walk(children.item(i), isCell)
                            }
                            when (name) {
                                "w:tc" -> sb.append('\t')
                                "w:tr" -> sb.append('\n')
                                "w:p" -> if (!insideCell) sb.append('\n')
                            }
                        }
                    }
                }
            }
        }
        walk(doc.documentElement, false)
        return sb.toString()
    }

    private fun extractXlsxText(bytes: ByteArray): String {
        var sharedXml: String? = null
        val sheetXmls = sortedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                when {
                    entry.name == "xl/sharedStrings.xml" -> sharedXml = zis.readBytes().toString(StandardCharsets.UTF_8)
                    entry.name.startsWith("xl/worksheets/sheet") && entry.name.endsWith(".xml") -> {
                        sheetXmls[entry.name] = zis.readBytes().toString(StandardCharsets.UTF_8)
                    }
                }
            }
        }
        if (sheetXmls.isEmpty()) throw IllegalArgumentException("No worksheets found in .xlsx file.")
        val sharedStrings = sharedXml?.let(::parseXlsxSharedStrings) ?: emptyList()
        val out = StringBuilder()
        for ((_, xml) in sheetXmls) {
            out.append(parseXlsxSheet(xml, sharedStrings)).append('\n')
        }
        return out.toString()
    }

    private fun parseXlsxSharedStrings(xml: String): List<String> {
        val doc = parseXmlDocument(xml) ?: return emptyList()
        val list = ArrayList<String>()
        val siNodes = doc.getElementsByTagName("si")
        for (i in 0 until siNodes.length) {
            list.add(siNodes.item(i).textContent.orEmpty())
        }
        return list
    }

    private fun parseXlsxSheet(xml: String, sharedStrings: List<String>): String {
        val doc = parseXmlDocument(xml) ?: return ""
        val out = StringBuilder()
        val rows = doc.getElementsByTagName("row")
        for (i in 0 until rows.length) {
            val row = rows.item(i) as? Element ?: continue
            val cells = row.getElementsByTagName("c")
            var firstCell = true
            for (j in 0 until cells.length) {
                val cell = cells.item(j) as? Element ?: continue
                val cellType = cell.getAttribute("t")
                val rawVal = if (cellType == "inlineStr") {
                    cell.textContent.orEmpty()
                } else {
                    cell.getElementsByTagName("v").item(0)?.textContent.orEmpty()
                }
                val resolved = if (cellType == "s") {
                    rawVal.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                } else {
                    rawVal
                }
                if (!firstCell) out.append('\t')
                out.append(resolved.replace('\t', ' ').replace('\n', ' '))
                firstCell = false
            }
            if (!firstCell) out.append('\n')
        }
        return out.toString()
    }

    private fun extractOpenDocumentText(bytes: ByteArray): String {
        val contentXml = readZipEntryText(bytes, "content.xml")
            ?: throw IllegalArgumentException("Invalid OpenDocument (.odt/.ods) file.")
        val doc = parseXmlDocument(contentXml) ?: throw IllegalArgumentException("Unreadable OpenDocument file.")
        val out = StringBuilder()

        fun walk(node: Node, insideCell: Boolean) {
            when (node.nodeType) {
                Node.TEXT_NODE -> out.append(node.nodeValue.orEmpty())
                Node.ELEMENT_NODE -> {
                    val elem = node as Element
                    val name = elem.tagName
                    if (name == "text:tab") {
                        out.append('\t')
                        return
                    }
                    val isCell = insideCell || name == "table:table-cell"
                    val children = elem.childNodes
                    for (i in 0 until children.length) {
                        walk(children.item(i), isCell)
                    }
                    when (name) {
                        "table:table-cell" -> out.append('\t')
                        "table:table-row" -> out.append('\n')
                        "text:p", "text:h" -> if (!insideCell) out.append('\n')
                    }
                }
            }
        }
        walk(doc.documentElement, false)
        return out.toString()
    }

    private fun readZipEntryText(bytes: ByteArray, entryName: String): String? {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (entry.name == entryName) {
                    return zis.readBytes().toString(StandardCharsets.UTF_8)
                }
            }
        }
        return null
    }

    private fun extractPdfText(bytes: ByteArray): String {
        val latin = String(bytes, Charset.forName("ISO-8859-1"))
        val out = StringBuilder()
        var searchFrom = 0
        while (true) {
            val streamIdx = latin.indexOf("stream", searchFrom)
            if (streamIdx < 0) break
            var dataStart = streamIdx + 6
            if (dataStart < latin.length && latin[dataStart] == '\r') dataStart++
            if (dataStart < latin.length && latin[dataStart] == '\n') dataStart++
            val endStreamIdx = latin.indexOf("endstream", dataStart)
            if (endStreamIdx < 0) break

            val rawStream = bytes.copyOfRange(dataStart, endStreamIdx)
            val decodedStream = inflatePdfStreamIfNeeded(rawStream)
            val textContent = String(decodedStream, Charset.forName("ISO-8859-1"))
            extractPdfOperatorsText(textContent, out)
            searchFrom = endStreamIdx + 9
        }
        if (out.isNotBlank()) return out.toString()
        extractPdfOperatorsText(latin, out)
        return out.toString()
    }

    private fun inflatePdfStreamIfNeeded(raw: ByteArray): ByteArray {
        val trimmed = if (raw.size >= 2 && raw[raw.size - 1] == '\n'.code.toByte()) {
            raw.copyOfRange(0, raw.size - if (raw[raw.size - 2] == '\r'.code.toByte()) 2 else 1)
        } else {
            raw
        }
        return try {
            val inflater = Inflater()
            inflater.setInput(trimmed)
            val buffer = ByteArray(8192)
            val out = ByteArrayOutputStream()
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    out.write(buffer, 0, count)
                }
            }
            inflater.end()
            val result = out.toByteArray()
            if (result.isNotEmpty()) result else trimmed
        } catch (_: Exception) {
            trimmed
        }
    }

    private fun extractPdfOperatorsText(content: String, out: StringBuilder) {
        var i = 0
        val len = content.length
        while (i < len) {
            if (content[i] == '(') {
                val literal = StringBuilder()
                i++
                var depth = 1
                while (i < len && depth > 0) {
                    val ch = content[i]
                    if (ch == '\\' && i + 1 < len) {
                        val next = content[i + 1]
                        when (next) {
                            'n' -> { literal.append('\n'); i += 2 }
                            'r' -> { literal.append('\r'); i += 2 }
                            't' -> { literal.append('\t'); i += 2 }
                            '(', ')', '\\' -> { literal.append(next); i += 2 }
                            else -> { literal.append(next); i += 2 }
                        }
                    } else if (ch == '(') {
                        depth++
                        literal.append(ch)
                        i++
                    } else if (ch == ')') {
                        depth--
                        if (depth > 0) literal.append(ch)
                        i++
                    } else {
                        literal.append(ch)
                        i++
                    }
                }
                val clean = literal.toString().filter { it == '\n' || it == '\t' || it.code >= 32 }
                if (clean.isNotBlank()) {
                    out.append(clean).append('\n')
                }
            } else {
                i++
            }
        }
    }

    private fun looksLikeHtml(text: String): Boolean {
        val lower = text.take(500).lowercase()
        return lower.contains("<html") || lower.contains("<table") ||
            lower.contains("<!doctype html") || (lower.contains("<ul") && lower.contains("<li"))
    }

    private fun stripHtmlToText(html: String): String {
        val withoutScripts = html
            .replace(Regex("(?is)<script.*?</script>"), "")
            .replace(Regex("(?is)<style.*?</style>"), "")
        val withSeparators = withoutScripts
            .replace(Regex("(?i)<t[dh][^>]*>"), "")
            .replace(Regex("(?i)</t[dh]>"), "\t")
            .replace(Regex("(?i)<br\\s*/?>|</tr>|</p>|</div>|</li>|</h[1-6]>"), "\n")
            .replace(Regex("<[^>]+>"), "")
        return decodeHtmlEntities(withSeparators)
    }

    private fun decodeHtmlEntities(text: String): String {
        return text
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
    }

    private fun stripRtfToText(rtf: String): String {
        val skipGroups = setOf("fonttbl", "colortbl", "stylesheet", "info", "pict", "object", "header", "footer")
        val out = StringBuilder()
        var depth = 0
        var skipDepth = Int.MAX_VALUE
        var i = 0
        while (i < rtf.length) {
            val ch = rtf[i]
            when (ch) {
                '{' -> {
                    depth++
                    val lookahead = rtf.substring(i + 1, minOf(rtf.length, i + 24)).lowercase()
                    if (skipGroups.any { lookahead.startsWith("\\$it") || lookahead.startsWith("\\*\\$it") }) {
                        skipDepth = minOf(skipDepth, depth)
                    }
                    i++
                }
                '}' -> {
                    if (depth == skipDepth) skipDepth = Int.MAX_VALUE
                    depth = (depth - 1).coerceAtLeast(0)
                    i++
                }
                '\\' -> {
                    if (i + 1 >= rtf.length) break
                    val next = rtf[i + 1]
                    if (next == '\\' || next == '{' || next == '}') {
                        if (depth < skipDepth) out.append(next)
                        i += 2
                    } else if (next == '\'' && i + 3 < rtf.length) {
                        val code = rtf.substring(i + 2, i + 4).toIntOrNull(16)
                        if (code != null && depth < skipDepth) out.append(code.toChar())
                        i += 4
                    } else {
                        var j = i + 1
                        while (j < rtf.length && rtf[j].isLetter()) j++
                        val word = rtf.substring(i + 1, j)
                        while (j < rtf.length && (rtf[j].isDigit() || rtf[j] == '-')) j++
                        if (j < rtf.length && rtf[j] == ' ') j++
                        if (depth < skipDepth) {
                            when (word) {
                                "par", "line" -> out.append('\n')
                                "tab" -> out.append('\t')
                            }
                        }
                        i = j
                    }
                }
                '\r', '\n' -> i++
                else -> {
                    if (depth < skipDepth) out.append(ch)
                    i++
                }
            }
        }
        return out.toString()
    }

    // ---- Markdown / LLM Text Parsing Helpers ----

    private fun extractFencedBlocks(text: String): List<String> {
        val regex = Regex("(?s)```[a-zA-Z0-9_-]*\\s*\\n(.*?)\\n```")
        return regex.findAll(text).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.toList()
    }

    private fun stripFenceMarkers(text: String): String {
        return text.lines()
            .filterNot { it.trim().startsWith("```") }
            .joinToString("\n")
    }

    private fun isDividerOrFence(line: String): Boolean {
        val t = line.trim()
        return t.startsWith("```") || t.matches(Regex("^[-=*_~]{3,}$"))
    }

    private fun isMarkdownSeparatorRow(line: String): Boolean {
        val stripped = line.trim().trim('|').replace(" ", "")
        return stripped.isNotEmpty() && stripped.all { it == '-' || it == ':' || it == '|' }
    }

    private fun detectSectionHeader(line: String): SectionKind? {
        val trimmed = line.trim()
        val isMarkdownHeading = trimmed.startsWith("#")
        val endsWithColon = trimmed.endsWith(":")
        val isWrappedBold = (trimmed.startsWith("**") && trimmed.endsWith("**")) ||
            (trimmed.startsWith("__") && trimmed.endsWith("__"))

        if (!isMarkdownHeading && !endsWithColon && !isWrappedBold) return null

        val plain = stripMarkdownDecorations(trimmed.trimStart('#').trimEnd(':')).lowercase()
        if (plain.length > 55) return null

        val isTransportHeader = plain.contains("transport") || plain.contains("carrier") ||
            plain.contains("logistics") || plain.contains("roadways")
        val isPartyHeader = plain.contains("party") || plain.contains("parties") ||
            plain.contains("customer") || plain.contains("client") || plain.contains("buyer")

        return when {
            isTransportHeader && !isPartyHeader -> SectionKind.TRANSPORT
            isPartyHeader && !isTransportHeader -> SectionKind.PARTY
            else -> null
        }
    }

    private data class YamlSubField(val key: String, val value: String, val isDashStart: Boolean)

    private fun parseYamlSubField(line: String): YamlSubField? {
        val trimmed = line.trim()
        val isDash = trimmed.startsWith("- ")
        val body = if (isDash) trimmed.removePrefix("- ").trim() else trimmed
        val colonIdx = body.indexOf(':')
        if (colonIdx <= 0) return null
        val key = body.substring(0, colonIdx).trim().lowercase()
        if (key !in NAME_KEYS && key !in TRANSPORT_KEYS && key !in PARTY_KEYS &&
            key !in PHONE_KEYS && key !in CITY_KEYS && key !in TYPE_KEYS
        ) {
            return null
        }
        val value = body.substring(colonIdx + 1).trim().trim('"', '\'')
        if (value.isEmpty()) return null
        return YamlSubField(key, value, isDash)
    }

    private fun parseNameMetadataAndRoute(
        rawSegment: String,
        section: SectionKind,
        target: DirectoryImportTarget,
        routeEntity: (String, SectionKind, String, String, SectionKind) -> Unit
    ) {
        var working = stripMarkdownDecorations(rawSegment).trim()
        if (working.isBlank()) return

        var phone = ""
        var city = ""

        // Extract parenthetical details: "Sharma Traders (Surat, 9876543210)"
        val parenMatch = Regex("^(.+?)\\s*\\(([^)]+)\\)\\s*$").matchEntire(working)
        if (parenMatch != null) {
            working = parenMatch.groupValues[1].trim()
            val meta = parenMatch.groupValues[2]
            for (part in meta.split(',', ';', '|', '-')) {
                val p = part.trim()
                if (PHONE_REGEX.matches(p.replace(" ", ""))) {
                    phone = p
                } else if (p.length in 2..32 && city.isBlank()) {
                    city = p
                }
            }
        }

        // Split trailing LLM commentary or location separated by " - " / " — " / " | "
        val sepParts = working.split(Regex("\\s+(?:—|–|\\|)\\s+|\\s+-\\s+"), limit = 3)
        var mainName = sepParts.first().trim()
        if (sepParts.size > 1) {
            for (extra in sepParts.drop(1)) {
                val e = extra.trim()
                if (phone.isBlank() && PHONE_REGEX.matches(e.replace(" ", ""))) {
                    phone = e
                } else if (city.isBlank() && e.length in 2..30 && e.split(' ').size <= 2) {
                    city = e
                }
            }
        }

        // Handle "Sharma Traders, Surat" or "Sharma Traders, 9876543210"
        val commaParts = mainName.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (commaParts.size in 2..3 && !looksLikeTransportName(commaParts[1])) {
            val second = commaParts[1]
            val third = commaParts.getOrNull(2).orEmpty()
            val secondIsPhone = PHONE_REGEX.matches(second.replace(" ", ""))
            val secondLooksCity = second.length <= 20 && second.split(' ').size <= 2
            if (secondIsPhone || secondLooksCity) {
                mainName = commaParts[0]
                if (secondIsPhone && phone.isBlank()) phone = second
                else if (city.isBlank()) city = second
                if (third.isNotBlank()) {
                    if (PHONE_REGEX.matches(third.replace(" ", "")) && phone.isBlank()) phone = third
                    else if (city.isBlank() && third.length <= 20) city = third
                }
            }
        }

        routeEntity(mainName, section, phone, city, SectionKind.NONE)
    }

    private fun splitInlineCommaListIfAppropriate(text: String): List<String>? {
        if (!text.contains(',') && !text.contains(';')) return null
        val sep = if (text.contains(';')) ';' else ','
        val parts = text.split(sep).map { it.trim() }.filter { it.isNotEmpty() }
        // Only treat as multi-item list if >= 3 items or each item looks like a standalone name without phone numbers
        if (parts.size < 2) return null
        if (parts.any { PHONE_REGEX.matches(it.replace(" ", "")) }) return null
        if (parts.size == 2 && parts[1].length <= 16 && !looksLikeTransportName(parts[1])) {
            // Likely "Name, City" pair rather than two names
            return null
        }
        return parts
    }

    private fun stripListDecorations(line: String): String {
        var s = line.trim()
        var prev: String
        do {
            prev = s
            s = LEADING_MARKER_REGEX.replace(s, "").trim()
        } while (s != prev)
        return stripMarkdownDecorations(s)
    }

    private fun stripMarkdownDecorations(text: String): String {
        return text
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .replace(Regex("\\*([^*]+)\\*"), "$1")
            .trim()
            .trim('"', '\'')
            .trim()
    }

    private fun cleanEntityName(raw: String): String? {
        val cleaned = stripMarkdownDecorations(raw)
            .replace(CITATION_REGEX, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd('.', ',', ';', ':')
            .trim()

        if (cleaned.length < 2 || cleaned.length > 80) return null
        val lower = cleaned.lowercase()
        if (lower in NOISE_EXACT) return null
        if (lower.startsWith("http://") || lower.startsWith("https://")) return null
        if (cleaned.all { it.isDigit() || !it.isLetterOrDigit() }) return null
        if (isConversationalNoise(cleaned)) return null
        return cleaned
    }

    private fun isConversationalNoise(line: String): Boolean {
        val lower = line.lowercase().trim()
        if (CONVERSATIONAL_PREFIXES.any { lower.startsWith(it) }) return true
        if (lower.endsWith("?") && lower.split(' ').size > 4) return true
        return false
    }

    private fun classifyTypeLabel(value: String): SectionKind {
        val lower = value.lowercase()
        return when {
            lower.contains("transport") || lower.contains("carrier") || lower.contains("logistics") -> SectionKind.TRANSPORT
            lower.contains("party") || lower.contains("customer") || lower.contains("billing") || lower.contains("client") -> SectionKind.PARTY
            else -> SectionKind.NONE
        }
    }

    private fun looksLikeTransportName(name: String): Boolean {
        val lower = name.lowercase()
        return TRANSPORT_KEYWORDS.any { kw -> lower.contains(kw) }
    }
}
