package com.example.timelog.util

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import com.example.timelog.data.EventRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Excel导出服务
 * 直接写入公共 Documents/时段记录 目录（Android 10+ MediaStore，无需任何存储权限，无需用户选择目录）
 */
object ExcelExportService {

    private const val MIME_TYPE_XLSX =
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    /** 相对路径：Documents/时段记录 */
    const val RELATIVE_DIR = "Documents/时段记录"

    /**
     * 导出记录到Excel
     * @return 成功时返回显示用路径，例如 Documents/时段记录/事件记录_2026年12月.xlsx
     */
    suspend fun exportRecords(
        context: Context,
        records: List<EventRecord>,
        fileName: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val displayName = if (fileName.endsWith(".xlsx")) fileName else "$fileName.xlsx"
        try {
            val resolver = context.contentResolver
            val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, MIME_TYPE_XLSX)
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOCUMENTS + "/时段记录"
                )
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }

            val uri = resolver.insert(collection, values)
                ?: return@withContext Result.failure(Exception("无法在 Documents 下创建文件"))

            try {
                resolver.openOutputStream(uri)?.use { out ->
                    writeXlsx(out, records)
                } ?: throw Exception("无法打开文件输出流")

                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }

            // 实际落盘路径（部分设备 DISPLAY_NAME 可能被自动改名，这里回读一次）
            val actualName = queryDisplayName(context, uri) ?: displayName
            Result.success("$RELATIVE_DIR/$actualName")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun queryDisplayName(context: Context, uri: android.net.Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    private fun writeXlsx(outputStream: OutputStream, records: List<EventRecord>) {
        val zos = ZipOutputStream(outputStream)
        zos.use { zip ->
            zip.writeEntry("[Content_Types].xml") { writer ->
                writer.write(
                    """
                    |<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    |<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                    |  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                    |  <Default Extension="xml" ContentType="application/xml"/>
                    |  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                    |  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                    |  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
                    |</Types>
                    """.trimMargin()
                )
            }

            zip.writeEntry("_rels/.rels") { writer ->
                writer.write(
                    """
                    |<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    |<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                    |  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
                    |</Relationships>
                    """.trimMargin()
                )
            }

            zip.writeEntry("xl/workbook.xml") { writer ->
                writer.write(
                    """
                    |<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    |<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                    |  <sheets>
                    |    <sheet name="事件记录" sheetId="1" r:id="rId1"/>
                    |  </sheets>
                    |</workbook>
                    """.trimMargin()
                )
            }

            zip.writeEntry("xl/_rels/workbook.xml.rels") { writer ->
                writer.write(
                    """
                    |<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    |<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                    |  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                    |  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
                    |</Relationships>
                    """.trimMargin()
                )
            }

            zip.writeEntry("xl/styles.xml") { writer ->
                writer.write(
                    """
                    |<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    |<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                    |  <fonts count="2">
                    |    <font><sz val="11"/><name val="Calibri"/></font>
                    |    <font><b/><sz val="11"/><name val="Calibri"/></font>
                    |  </fonts>
                    |  <fills count="2">
                    |    <fill><patternFill patternType="none"/></fill>
                    |    <fill><patternFill patternType="gray125"/></fill>
                    |  </fills>
                    |  <borders count="1">
                    |    <border><left/><right/><top/><bottom/><diagonal/></border>
                    |  </borders>
                    |  <cellStyleXfs count="1">
                    |    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
                    |  </cellStyleXfs>
                    |  <cellXfs count="2">
                    |    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
                    |    <xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>
                    |  </cellXfs>
                    |  <cellStyles count="1">
                    |    <cellStyle name="Normal" xfId="0" builtinId="0"/>
                    |  </cellStyles>
                    |</styleSheet>
                    """.trimMargin()
                )
            }

            zip.writeEntry("xl/worksheets/sheet1.xml") { writer ->
                writeSheet(writer, records)
            }
        }
    }

    private fun writeSheet(writer: java.io.Writer, records: List<EventRecord>) {
        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.appendLine("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.appendLine("""<cols><col min="1" max="1" width="20" customWidth="1"/><col min="2" max="2" width="12" customWidth="1"/><col min="3" max="3" width="12" customWidth="1"/><col min="4" max="4" width="40" customWidth="1"/><col min="5" max="5" width="10" customWidth="1"/></cols>""")
        sb.appendLine("""<sheetData>""")

        // 表头固定：日期、天气、温度、事件、概率（使用加粗样式 s=1）
        sb.appendLine("""<row r="1">""")
        sb.appendLine("""<c r="A1" s="1" t="inlineStr"><is><t>日期</t></is></c>""")
        sb.appendLine("""<c r="B1" s="1" t="inlineStr"><is><t>天气</t></is></c>""")
        sb.appendLine("""<c r="C1" s="1" t="inlineStr"><is><t>温度</t></is></c>""")
        sb.appendLine("""<c r="D1" s="1" t="inlineStr"><is><t>事件</t></is></c>""")
        sb.appendLine("""<c r="E1" s="1" t="inlineStr"><is><t>概率</t></is></c>""")
        sb.appendLine("""</row>""")

        // 日期列由 timestamp 临时格式化为 yyyy/M/d HH:mm
        val dateFormatter = java.text.SimpleDateFormat(
            "yyyy/M/d HH:mm",
            java.util.Locale.getDefault()
        )
        records.forEachIndexed { index, record ->
            val rowNum = index + 2
            val dateStr = escapeXml(dateFormatter.format(java.util.Date(record.timestamp)))
            val weatherStr = escapeXml(record.weather.orEmpty())
            val temperatureStr = escapeXml(record.temperatureText.orEmpty())
            val eventText = escapeXml(record.eventText)
            val probabilityStr = escapeXml(record.probability.orEmpty())
            sb.appendLine("""<row r="$rowNum">""")
            sb.appendLine("""<c r="A$rowNum" t="inlineStr"><is><t xml:space="preserve">$dateStr</t></is></c>""")
            sb.appendLine("""<c r="B$rowNum" t="inlineStr"><is><t xml:space="preserve">$weatherStr</t></is></c>""")
            sb.appendLine("""<c r="C$rowNum" t="inlineStr"><is><t xml:space="preserve">$temperatureStr</t></is></c>""")
            sb.appendLine("""<c r="D$rowNum" t="inlineStr"><is><t xml:space="preserve">$eventText</t></is></c>""")
            sb.appendLine("""<c r="E$rowNum" t="inlineStr"><is><t xml:space="preserve">$probabilityStr</t></is></c>""")
            sb.appendLine("""</row>""")
        }

        sb.appendLine("""</sheetData>""")
        sb.appendLine("""</worksheet>""")
        writer.write(sb.toString())
    }

    private fun escapeXml(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }

    /** 写入一个zip条目；注意不能关闭底层流，否则后续条目写入会“流已关闭” */
    private fun ZipOutputStream.writeEntry(name: String, block: (OutputStreamWriter) -> Unit) {
        putNextEntry(ZipEntry(name))
        val writer = OutputStreamWriter(this, Charsets.UTF_8)
        block(writer)
        writer.flush()
        closeEntry()
    }

    fun generateFileNameByRange(startTime: Long, endTime: Long): String {
        val calStart = java.util.Calendar.getInstance().apply { timeInMillis = startTime }
        val calEnd = java.util.Calendar.getInstance().apply { timeInMillis = endTime }
        val y1 = calStart.get(java.util.Calendar.YEAR)
        val m1 = calStart.get(java.util.Calendar.MONTH) + 1
        val y2 = calEnd.get(java.util.Calendar.YEAR)
        val m2 = calEnd.get(java.util.Calendar.MONTH) + 1
        return if (y1 == y2 && m1 == m2) {
            "事件记录_${y1}年${String.format("%02d", m1)}月"
        } else {
            "事件记录_${y1}${String.format("%02d", m1)}-${y2}${String.format("%02d", m2)}"
        }
    }

    fun generateFileNameByYearMonth(year: Int, month: Int): String {
        return "事件记录_${year}年${String.format("%02d", month)}月"
    }

    fun generateFileNameByYear(year: Int): String {
        return "事件记录_${year}年"
    }
}
