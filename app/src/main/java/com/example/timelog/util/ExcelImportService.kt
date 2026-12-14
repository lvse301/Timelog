package com.example.timelog.util

import android.content.Context
import android.net.Uri
import android.util.Xml
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.zip.ZipFile
import kotlin.math.floor

data class ImportRow(
    val rowNumber: Int,
    val dateCell: ImportCell?,
    val weather: String?,
    val temperatureText: String?,
    val eventText: String?,
    val probability: String?
)

data class ImportCell(
    val textValue: String?,
    val excelSerial: Double?,
    val isExcelDate: Boolean
)

sealed class ImportParseResult {
    data class Success(val rows: List<ImportRow>) : ImportParseResult()

    data class HeaderMissing(
        val message: String = "文件缺少必要表头（日期 / 天气 / 温度 / 事件 / 概率）",
        /** 当前文件中实际识别到的全部表头，便于排查 */
        val detectedHeaders: List<String> = emptyList()
    ) : ImportParseResult()

    data class Error(val message: String) : ImportParseResult()
}

object ExcelImportService {

    private const val WORKBOOK_PATH = "xl/workbook.xml"
    private const val WORKBOOK_RELS_PATH = "xl/_rels/workbook.xml.rels"
    private const val DEFAULT_STYLES_PATH = "xl/styles.xml"
    private const val DEFAULT_SHARED_STRINGS_PATH = "xl/sharedStrings.xml"
    private const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L

    // V1.2 固定表头
    private const val HEADER_DATE = "日期"
    private const val HEADER_WEATHER = "天气"
    private const val HEADER_TEMPERATURE = "温度"
    private const val HEADER_EVENT = "事件"
    private const val HEADER_PROBABILITY = "概率"

    // 日期只支持 yyyy/M/d HH:mm（如 2026/2/1 16:19）
    private const val DATE_PATTERN = "yyyy/M/d HH:mm"
    private val DATE_REGEX = Regex("""\d{4}/\d{1,2}/\d{1,2} \d{1,2}:\d{2}""")

    // 表头清洗：去掉不可见控制字符、零宽字符、不间断空格
    private val INVISIBLE_CHARS =
        Regex("[\\u0000-\\u001F\\u007F-\\u009F\\u00A0\\u200B-\\u200D\\uFEFF]")

    /** 表头/文本归一化：清除首尾空格与不可见字符 */
    private fun normalizeHeader(raw: String?): String =
        raw?.replace(INVISIBLE_CHARS, "")?.trim().orEmpty()

    private val excelBaseDate = LocalDate.of(1899, 12, 30)

    suspend fun readRows(context: Context, uri: Uri): ImportParseResult =
        withContext(Dispatchers.IO) {
            var tempFile: File? = null
            try {
                val file = File.createTempFile("timelog_import_", ".xlsx", context.cacheDir)
                tempFile = file
                val inputStream = context.contentResolver.openInputStream(uri)
                    ?: throw IOException("无法打开所选文件")
                inputStream.use { input ->
                    FileOutputStream(file).use { output ->
                        input.copyTo(output)
                    }
                }

                ZipFile(file).use(::readWorkbook)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ImportParseResult.Error(
                    e.message?.takeIf { it.isNotBlank() } ?: "文件损坏或格式不受支持"
                )
            } finally {
                tempFile?.delete()
            }
        }

    fun parseTimestamp(cell: ImportCell?): Long? {
        if (cell == null) return null

        // Excel 将日期识别为原生日期类型时（数值序列），按同一时间语义转换
        if (cell.isExcelDate) {
            cell.excelSerial?.let { serial ->
                excelSerialToTimestamp(serial)?.let { return it }
            }
        }

        // 文本日期：仅支持 yyyy/M/d HH:mm，其余一律跳过
        val text = cell.textValue?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (!DATE_REGEX.matches(text)) return null

        val parser = SimpleDateFormat(DATE_PATTERN, Locale.ROOT).apply {
            isLenient = false
        }
        val position = ParsePosition(0)
        val date = parser.parse(text, position)
        return if (date != null && position.errorIndex < 0 && position.index == text.length) {
            date.time
        } else {
            null
        }
    }

    /** 单元格文本（数字/文本统一转字符串），空单元格返回 null */
    fun parseText(cell: ImportCell?): String? =
        cell?.textValue?.trim()?.takeIf { it.isNotEmpty() }

    private fun excelSerialToTimestamp(serial: Double): Long? {
        if (serial.isNaN() || serial.isInfinite() || serial < 0.0) return null

        return runCatching {
            val wholeDays = floor(serial)
            var days = wholeDays.toLong()
            var timeMillis = Math.round((serial - wholeDays) * MILLIS_PER_DAY)
            if (timeMillis == MILLIS_PER_DAY) {
                days += 1
                timeMillis = 0
            }

            excelBaseDate.plusDays(days)
                .atStartOfDay()
                .plusNanos(timeMillis * 1_000_000L)
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        }.getOrNull()
    }

    private fun readWorkbook(zip: ZipFile): ImportParseResult {
        val relationships = readRelationships(zip)
        val firstSheetRelationshipId = readFirstSheetRelationshipId(zip)
        val firstSheetRelationship = relationships[firstSheetRelationshipId]
            ?: throw IOException("找不到第一张工作表对应的文件")
        if (firstSheetRelationship.targetMode.equals("External", ignoreCase = true)) {
            throw IOException("第一张工作表是外部引用，无法导入")
        }

        val sheetPath = resolveZipPath(WORKBOOK_PATH, firstSheetRelationship.target)
            ?: throw IOException("第一张工作表路径无效")
        val stylesPath = findRelatedPartPath(relationships, "styles") ?: DEFAULT_STYLES_PATH
        val sharedStringsPath = findRelatedPartPath(relationships, "sharedStrings")
            ?: DEFAULT_SHARED_STRINGS_PATH

        val styles = if (zip.getEntry(stylesPath) == null) {
            StyleInfo.EMPTY
        } else {
            readStyles(zip, stylesPath)
        }
        val sharedStrings = if (zip.getEntry(sharedStringsPath) == null) {
            emptyList()
        } else {
            readSharedStrings(zip, sharedStringsPath)
        }

        return readSheet(zip, sheetPath, styles, sharedStrings)
    }

    private fun readFirstSheetRelationshipId(zip: ZipFile): String =
        readRequiredXml(zip, WORKBOOK_PATH) { parser ->
            var relationshipId: String? = null
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG && parser.name == "sheet") {
                    relationshipId = attribute(parser, "id")
                    break
                }
                eventType = parser.next()
            }
            relationshipId ?: throw IOException("工作簿中没有可读取的工作表")
        }

    private fun readRelationships(zip: ZipFile): Map<String, Relationship> =
        readRequiredXml(zip, WORKBOOK_RELS_PATH) { parser ->
            val relationships = linkedMapOf<String, Relationship>()
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG && parser.name == "Relationship") {
                    val id = attribute(parser, "Id")
                    val target = attribute(parser, "Target")
                    if (id != null && target != null) {
                        relationships[id] = Relationship(
                            target = target,
                            type = attribute(parser, "Type").orEmpty(),
                            targetMode = attribute(parser, "TargetMode")
                        )
                    }
                }
                eventType = parser.next()
            }
            relationships
        }

    private fun findRelatedPartPath(
        relationships: Map<String, Relationship>,
        typeName: String
    ): String? {
        return relationships.values.firstOrNull { relationship ->
            relationship.type.endsWith("/$typeName") &&
                !relationship.targetMode.equals("External", ignoreCase = true)
        }?.let { resolveZipPath(WORKBOOK_PATH, it.target) }
    }

    private fun resolveZipPath(basePartPath: String, target: String): String? {
        val normalizedTarget = target.replace('\\', '/')
        val combinedPath = if (normalizedTarget.startsWith('/')) {
            normalizedTarget.substring(1)
        } else {
            val baseDirectory = basePartPath.substringBeforeLast('/', "")
            if (baseDirectory.isEmpty()) normalizedTarget else "$baseDirectory/$normalizedTarget"
        }

        val segments = mutableListOf<String>()
        for (segment in combinedPath.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> {
                    if (segments.isEmpty()) return null
                    segments.removeAt(segments.lastIndex)
                }
                else -> segments.add(segment)
            }
        }
        return segments.joinToString("/").takeIf { it.isNotEmpty() }
    }

    private fun readStyles(zip: ZipFile, path: String): StyleInfo =
        readRequiredXml(zip, path) { parser ->
            val customFormats = mutableMapOf<Int, String>()
            val cellFormatIds = mutableListOf<Int>()
            var insideCellXfs = false
            var eventType = parser.eventType

            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "numFmt" -> {
                            val id = attribute(parser, "numFmtId")?.toIntOrNull()
                            val formatCode = attribute(parser, "formatCode")
                            if (id != null && formatCode != null) {
                                customFormats[id] = formatCode
                            }
                        }
                        "cellXfs" -> insideCellXfs = true
                        "xf" -> if (insideCellXfs) {
                            cellFormatIds.add(
                                attribute(parser, "numFmtId")?.toIntOrNull() ?: 0
                            )
                        }
                    }
                    XmlPullParser.END_TAG -> if (parser.name == "cellXfs") {
                        insideCellXfs = false
                    }
                }
                eventType = parser.next()
            }
            StyleInfo(customFormats, cellFormatIds)
        }

    private fun isDateStyle(styleIndex: Int, styles: StyleInfo): Boolean {
        val formatId = styles.cellFormatIds.getOrNull(styleIndex) ?: return false
        if (formatId in 14..22) return true
        return styles.customFormats[formatId]?.let(::containsDateTimeSymbol) == true
    }

    private fun containsDateTimeSymbol(formatCode: String): Boolean {
        var index = 0
        var insideQuotes = false
        while (index < formatCode.length) {
            when (val char = formatCode[index]) {
                '"' -> insideQuotes = !insideQuotes
                '\\' -> if (!insideQuotes) index += 1
                '[' -> if (!insideQuotes) {
                    val closeIndex = formatCode.indexOf(']', index + 1)
                    if (closeIndex < 0) return false
                    val content = formatCode.substring(index + 1, closeIndex)
                    if (content.isNotEmpty() && content.all { it.isDateTimeSymbol() }) {
                        return true
                    }
                    index = closeIndex
                }
                '_', '*' -> if (!insideQuotes) index += 1
                else -> if (!insideQuotes && char.isDateTimeSymbol()) return true
            }
            index += 1
        }
        return false
    }

    private fun Char.isDateTimeSymbol(): Boolean =
        this == 'y' || this == 'Y' ||
            this == 'm' || this == 'M' ||
            this == 'd' || this == 'D' ||
            this == 'h' || this == 'H' ||
            this == 's' || this == 'S'

    private fun readSharedStrings(zip: ZipFile, path: String): List<String> =
        readRequiredXml(zip, path) { parser ->
            val strings = mutableListOf<String>()
            var currentString: StringBuilder? = null
            var insidePhoneticText = false
            var eventType = parser.eventType

            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "si" -> currentString = StringBuilder()
                        "rPh" -> insidePhoneticText = true
                        "t" -> if (currentString != null && !insidePhoneticText) {
                            currentString.append(parser.nextText())
                        }
                    }
                    XmlPullParser.END_TAG -> when (parser.name) {
                        "si" -> {
                            strings.add(currentString?.toString().orEmpty())
                            currentString = null
                        }
                        "rPh" -> insidePhoneticText = false
                    }
                }
                eventType = parser.next()
            }
            strings
        }

    private fun readSheet(
        zip: ZipFile,
        path: String,
        styles: StyleInfo,
        sharedStrings: List<String>
    ): ImportParseResult = readRequiredXml(zip, path) { parser ->
        val rows = mutableListOf<ImportRow>()
        var dateColumn: Int? = null
        var weatherColumn: Int? = null
        var temperatureColumn: Int? = null
        var eventColumn: Int? = null
        var probabilityColumn: Int? = null
        var headerParsed = false
        var nextRowNumber = 1
        var eventType = parser.eventType

        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG && parser.name == "row") {
                // 表头解析前只能读全量单元格，解析后只读这 5 列
                val requiredColumns = if (headerParsed) {
                    setOfNotNull(
                        dateColumn,
                        weatherColumn,
                        temperatureColumn,
                        eventColumn,
                        probabilityColumn
                    )
                } else {
                    null
                }
                val row = readRow(
                    parser = parser,
                    styles = styles,
                    sharedStrings = sharedStrings,
                    requiredColumns = requiredColumns,
                    fallbackRowNumber = nextRowNumber
                )
                nextRowNumber = row.rowNumber + 1

                if (!headerParsed) {
                    // 第一行固定为表头；不限制列顺序，按归一化后的表头名称匹配
                    headerParsed = true
                    val detectedHeaders = mutableListOf<String>()
                    for ((column, cell) in row.cells) {
                        val header = normalizeHeader(cell.textValue)
                        if (header.isEmpty()) continue
                        if (header !in detectedHeaders) detectedHeaders.add(header)
                        when (header) {
                            HEADER_DATE -> if (dateColumn == null) dateColumn = column
                            HEADER_WEATHER -> if (weatherColumn == null) weatherColumn = column
                            HEADER_TEMPERATURE -> if (temperatureColumn == null) temperatureColumn = column
                            HEADER_EVENT -> if (eventColumn == null) eventColumn = column
                            HEADER_PROBABILITY -> if (probabilityColumn == null) probabilityColumn = column
                        }
                    }
                    if (dateColumn == null || weatherColumn == null || temperatureColumn == null ||
                        eventColumn == null || probabilityColumn == null
                    ) {
                        return@readRequiredXml ImportParseResult.HeaderMissing(
                            detectedHeaders = detectedHeaders
                        )
                    }
                } else {
                    val cDate = dateColumn
                    val cWeather = weatherColumn
                    val cTemperature = temperatureColumn
                    val cEvent = eventColumn
                    val cProbability = probabilityColumn
                    if (cDate != null && cWeather != null && cTemperature != null &&
                        cEvent != null && cProbability != null
                    ) {
                        val dateCell = row.cells[cDate]
                        val weatherCell = row.cells[cWeather]
                        val temperatureCell = row.cells[cTemperature]
                        val eventCell = row.cells[cEvent]
                        val probabilityCell = row.cells[cProbability]
                        if (dateCell != null || weatherCell != null || temperatureCell != null ||
                            eventCell != null || probabilityCell != null
                        ) {
                            rows.add(
                                ImportRow(
                                    rowNumber = row.rowNumber,
                                    dateCell = dateCell,
                                    weather = parseText(weatherCell),
                                    temperatureText = parseText(temperatureCell),
                                    eventText = parseText(eventCell),
                                    probability = parseText(probabilityCell)
                                )
                            )
                        }
                    }
                }
            }
            eventType = parser.next()
        }

        if (dateColumn == null || weatherColumn == null || temperatureColumn == null ||
            eventColumn == null || probabilityColumn == null
        ) {
            ImportParseResult.HeaderMissing()
        } else {
            ImportParseResult.Success(rows)
        }
    }

    private fun readRow(
        parser: XmlPullParser,
        styles: StyleInfo,
        sharedStrings: List<String>,
        requiredColumns: Set<Int>?,
        fallbackRowNumber: Int
    ): RowData {
        val declaredRowNumber = attribute(parser, "r")?.toIntOrNull()?.takeIf { it > 0 }
        var referencedRowNumber: Int? = null
        val cells = mutableMapOf<Int, ImportCell>()
        var eventType = parser.eventType

        while (true) {
            if (eventType == XmlPullParser.END_TAG && parser.name == "row") break
            if (eventType == XmlPullParser.END_DOCUMENT) {
                throw IOException("工作表 XML 不完整")
            }

            if (eventType == XmlPullParser.START_TAG && parser.name == "c") {
                val reference = attribute(parser, "r")?.let(::parseCellReference)
                if (referencedRowNumber == null) referencedRowNumber = reference?.rowNumber
                val column = reference?.column
                if (column == null || (requiredColumns != null && column !in requiredColumns)) {
                    skipCurrentElement(parser)
                } else {
                    cells[column] = readCell(parser, styles, sharedStrings)
                }
            }
            eventType = parser.next()
        }

        return RowData(
            rowNumber = declaredRowNumber ?: referencedRowNumber ?: fallbackRowNumber,
            cells = cells
        )
    }

    private fun readCell(
        parser: XmlPullParser,
        styles: StyleInfo,
        sharedStrings: List<String>
    ): ImportCell {
        val type = attribute(parser, "t")
        val styleIndex = attribute(parser, "s")?.toIntOrNull()
        val isExcelDate = styleIndex?.let { isDateStyle(it, styles) } == true
        var rawValue: String? = null
        val inlineText = StringBuilder()
        var insidePhoneticText = false
        var eventType = parser.eventType

        while (true) {
            eventType = parser.next()
            if (eventType == XmlPullParser.END_DOCUMENT) {
                throw IOException("工作表单元格 XML 不完整")
            }
            if (eventType == XmlPullParser.END_TAG && parser.name == "c") break

            if (eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "v" -> rawValue = parser.nextText()
                    "rPh" -> insidePhoneticText = true
                    "t" -> if (type == "inlineStr" && !insidePhoneticText) {
                        inlineText.append(parser.nextText())
                    }
                }
            } else if (eventType == XmlPullParser.END_TAG && parser.name == "rPh") {
                insidePhoneticText = false
            }
        }

        val textValue = when (type) {
            "s" -> rawValue?.let { value ->
                val index = value.toIntOrNull()
                    ?: throw IOException("共享字符串索引无效")
                sharedStrings.getOrNull(index)
                    ?: throw IOException("共享字符串索引超出范围")
            }
            "inlineStr" -> inlineText.toString()
            else -> rawValue
        }
        val excelSerial = if (type == null || type == "n") {
            rawValue?.toDoubleOrNull()
        } else {
            null
        }

        return ImportCell(
            textValue = textValue,
            excelSerial = excelSerial,
            isExcelDate = isExcelDate
        )
    }

    private fun parseCellReference(reference: String): CellReference? {
        var index = 0
        var column = 0L
        while (index < reference.length) {
            val char = reference[index]
            val letterValue = when (char) {
                in 'A'..'Z' -> char - 'A' + 1
                in 'a'..'z' -> char - 'a' + 1
                else -> break
            }
            column = column * 26 + letterValue
            if (column > Int.MAX_VALUE) return null
            index += 1
        }
        if (index == 0) return null

        val rowNumber = reference.substring(index).toIntOrNull()?.takeIf { it > 0 }
            ?: return null
        return CellReference(column.toInt(), rowNumber)
    }

    private fun skipCurrentElement(parser: XmlPullParser) {
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> depth += 1
                XmlPullParser.END_TAG -> depth -= 1
                XmlPullParser.END_DOCUMENT -> throw IOException("XML 不完整")
            }
        }
    }

    private fun attribute(parser: XmlPullParser, localName: String): String? {
        parser.getAttributeValue(null, localName)?.let { return it }
        for (index in 0 until parser.attributeCount) {
            val name = parser.getAttributeName(index)
            if (name == localName || name.substringAfterLast(':') == localName) {
                return parser.getAttributeValue(index)
            }
        }
        return null
    }

    private fun <T> readRequiredXml(
        zip: ZipFile,
        path: String,
        block: (XmlPullParser) -> T
    ): T {
        val entry = zip.getEntry(path) ?: throw IOException("XLSX 缺少 $path")
        return zip.getInputStream(entry).use { input ->
            val parser = Xml.newPullParser().apply {
                setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
                setInput(input, null)
            }
            block(parser)
        }
    }

    private data class Relationship(
        val target: String,
        val type: String,
        val targetMode: String?
    )

    private data class StyleInfo(
        val customFormats: Map<Int, String>,
        val cellFormatIds: List<Int>
    ) {
        companion object {
            val EMPTY = StyleInfo(emptyMap(), emptyList())
        }
    }

    private data class CellReference(val column: Int, val rowNumber: Int)

    private data class RowData(
        val rowNumber: Int,
        val cells: Map<Int, ImportCell>
    )
}
