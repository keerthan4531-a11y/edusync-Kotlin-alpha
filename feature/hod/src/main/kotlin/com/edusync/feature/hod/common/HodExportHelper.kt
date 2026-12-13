package com.edusync.feature.hod.common

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.edusync.core.data.HodRepository
import com.edusync.core.designsystem.GlassToast
import com.edusync.core.model.HodReportItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal object HodExportHelper {

    private val fallbackScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private const val MAX_CACHED_EXPORTS = 10
    private const val CACHE_TTL_MS = 24L * 60L * 60L * 1000L

    fun exportDepartmentAnalyticsCsv(context: Context, scope: CoroutineScope = fallbackScope) {
        val settings = HodRepository.settings
        val faculty = HodRepository.faculty()
        val courses = HodRepository.courses()
        val resources = HodRepository.resources()
        val approvals = HodRepository.approvals()
        val syllabus = HodRepository.syllabusProgress()

        val safeDept = settings.deptCode.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "dept" }
        val fileName = "edusync_${safeDept}_analytics.csv"

        runAsyncExport(context, scope, fileName, "text/csv") {
            val csv = buildString {
                appendLine("Section,Item,Detail,Metric")
                appendLine("Department,${csvSafe(settings.deptName)},${csvSafe(settings.deptCode)},${csvSafe(settings.academicYear)}")
                appendLine("Summary,Faculty Count,Active: ${faculty.count { it.status == "Active" }},${faculty.size}")
                appendLine("Summary,Syllabus Progress,${syllabus.first} of ${syllabus.second} topics,Completed")
                appendLine("Summary,Pending Approvals,${approvals.count { it.status.name == "PENDING" }},Total: ${approvals.size}")
                faculty.forEach { f ->
                    val rating = String.format(Locale.US, "%.1f", f.rating)
                    appendLine("Faculty,${csvSafe(f.name)},${csvSafe(f.status)},Rating $rating / Workload ${f.workloadPercent}%")
                }
                courses.forEach { c ->
                    appendLine("Course,${csvSafe(c.code)},${csvSafe(c.title)},${csvSafe(c.faculty)} (${c.credits} cr)")
                }
                resources.forEach { r ->
                    appendLine("Resource,${csvSafe(r.name)},${csvSafe(r.location)},${csvSafe(r.status)}")
                }
            }
            csv.toByteArray(Charsets.UTF_8)
        }
    }

    fun exportReportFile(context: Context, report: HodReportItem, scope: CoroutineScope = fallbackScope) {
        val safeTitle = report.title.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "report" }
        val settings = HodRepository.settings
        val faculty = HodRepository.faculty()
        val courses = HodRepository.courses()
        val approvals = HodRepository.approvals()
        val normalized = HodRepository.normalizeReportFormat(report.format)

        when (normalized) {
            "PDF" -> runAsyncExport(context, scope, "${safeTitle}.pdf", "application/pdf") {
                val lines = buildList {
                    add("${settings.deptName} (${settings.deptCode}) — ${settings.academicYear}")
                    add("Report: ${report.title}")
                    add("Category: ${report.type}  |  Author: ${report.author}  |  Date: ${report.date}")
                    add("")
                    add("Faculty Summary (${faculty.size} total, avg rating ${String.format(Locale.US, "%.1f", HodRepository.averageFacultyRating())}/5.0):")
                    faculty.forEach { f ->
                        add(" - ${f.name} [${f.status}] · ${f.classesCount} classes · ${f.workloadPercent}% load")
                    }
                    add("")
                    add("Courses (${courses.size}) & Pending Approvals (${approvals.count { it.status.name == "PENDING" }}):")
                    courses.forEach { c ->
                        add(" - ${c.code}: ${c.title} (${c.type}, ${c.faculty})")
                    }
                }
                renderSimplePdf(report.title, lines)
            }
            "Excel" -> runAsyncExport(
                context,
                scope,
                "${safeTitle}.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            ) {
                val rows = buildList {
                    add(listOf("Report", report.title, report.type, report.author, report.date))
                    add(listOf("Department", settings.deptName, settings.deptCode, settings.academicYear, ""))
                    add(listOf("Faculty", "Email", "Status", "Rating", "Workload"))
                    faculty.forEach { f ->
                        add(listOf(f.name, f.email, f.status, String.format(Locale.US, "%.1f", f.rating), "${f.workloadPercent}%"))
                    }
                    add(listOf("Course Code", "Course Title", "Type", "Faculty", "Status"))
                    courses.forEach { c ->
                        add(listOf(c.code, c.title, c.type, c.faculty, c.status))
                    }
                }
                renderSimpleXlsx(settings.deptCode.ifBlank { "Report" }, rows)
            }
            "JSON" -> runAsyncExport(context, scope, "${safeTitle}.json", "application/json") {
                val json = buildString {
                    appendLine("{")
                    appendLine("  \"title\": \"${jsonSafe(report.title)}\",")
                    appendLine("  \"type\": \"${jsonSafe(report.type)}\",")
                    appendLine("  \"department\": \"${jsonSafe(settings.deptName)}\",")
                    appendLine("  \"facultyCount\": ${faculty.size},")
                    appendLine("  \"courseCount\": ${courses.size},")
                    appendLine("  \"pendingApprovals\": ${approvals.count { it.status.name == "PENDING" }}")
                    appendLine("}")
                }
                json.toByteArray(Charsets.UTF_8)
            }
            else -> runAsyncExport(context, scope, "${safeTitle}.csv", "text/csv") {
                val csv = buildString {
                    appendLine("Title,Category,Author,Date,Department")
                    appendLine("${csvSafe(report.title)},${csvSafe(report.type)},${csvSafe(report.author)},${csvSafe(report.date)},${csvSafe(settings.deptCode)}")
                    appendLine()
                    appendLine("Faculty,Email,Status,Rating,Workload")
                    faculty.forEach { f ->
                        appendLine("${csvSafe(f.name)},${csvSafe(f.email)},${csvSafe(f.status)},${f.rating},${f.workloadPercent}%")
                    }
                }
                csv.toByteArray(Charsets.UTF_8)
            }
        }
    }

    private fun runAsyncExport(
        context: Context,
        scope: CoroutineScope,
        fileName: String,
        mimeType: String,
        produceBytes: () -> ByteArray
    ) {
        val appContext = context.applicationContext
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = produceBytes()
                    val exportDir = File(appContext.cacheDir, "exports").apply { mkdirs() }
                    pruneOldExports(exportDir)
                    val cleanName = fileName
                        .replace(Regex("[^A-Za-z0-9._-]"), "_")
                        .trimStart('.')
                        .ifEmpty { "export.dat" }
                    val outFile = File(exportDir, cleanName)
                    val baseCanonical = exportDir.canonicalPath + File.separator
                    require(outFile.canonicalPath.startsWith(baseCanonical)) { "Invalid export path" }
                    FileOutputStream(outFile).use { it.write(bytes) }
                    cleanName to FileProvider.getUriForFile(
                        appContext,
                        "${appContext.packageName}.fileprovider",
                        outFile
                    )
                }
            }
            result.onSuccess { (cleanName, uri) ->
                runCatching {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = mimeType
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, cleanName)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(intent, "Export $cleanName")
                    if (context !is android.app.Activity) {
                        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(chooser)
                }.onFailure { err ->
                    GlassToast.show(appContext, "No share app available: ${err.message ?: "error"}")
                }
            }.onFailure { err ->
                GlassToast.show(appContext, "Export failed: ${err.message ?: "Unable to share file"}")
            }
        }
    }

    private fun pruneOldExports(exportDir: File) {
        val files = exportDir.listFiles()?.toList().orEmpty()
        val cutoff = System.currentTimeMillis() - CACHE_TTL_MS
        files.filter { it.lastModified() < cutoff }.forEach { it.delete() }
        val remaining = exportDir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
        if (remaining.size >= MAX_CACHED_EXPORTS) {
            remaining.drop(MAX_CACHED_EXPORTS - 1).forEach { it.delete() }
        }
    }

    private fun renderSimplePdf(title: String, lines: List<String>): ByteArray {
        val doc = PdfDocument()
        try {
            val pageWidth = 595
            val pageHeight = 842
            val marginX = 40f
            val maxTextWidth = pageWidth - (marginX * 2)

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 18f
                isFakeBoldText = true
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.DKGRAY
                textSize = 11.5f
            }

            val wrappedLines = buildList {
                for (line in lines) {
                    if (line.isBlank()) {
                        add("")
                    } else {
                        addAll(wrapText(line, bodyPaint, maxTextWidth))
                    }
                }
            }

            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
            var canvas = page.canvas
            var y = 52f

            for (titleLine in wrapText(title, titlePaint, maxTextWidth)) {
                canvas.drawText(titleLine, marginX, y, titlePaint)
                y += 24f
            }
            y += 8f

            for (line in wrappedLines) {
                if (y > pageHeight - 44f) {
                    doc.finishPage(page)
                    pageNum++
                    page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                    canvas = page.canvas
                    y = 52f
                }
                if (line.isNotEmpty()) {
                    canvas.drawText(line, marginX, y, bodyPaint)
                }
                y += 18f
            }
            doc.finishPage(page)

            val out = ByteArrayOutputStream()
            doc.writeTo(out)
            return out.toByteArray()
        } finally {
            doc.close()
        }
    }

    internal fun renderSimpleXlsx(sheetTitle: String, rows: List<List<String>>): ByteArray {
        val safeSheet = xmlSafe(sheetTitle.take(31).ifBlank { "Report" })
        val sheetXml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
            rows.forEachIndexed { rIdx, row ->
                val rowNum = rIdx + 1
                append("""<row r="$rowNum">""")
                row.forEachIndexed { cIdx, cell ->
                    val colRef = "${colLetters(cIdx)}$rowNum"
                    val safeCell = xmlSafe(neutralizeFormula(cell))
                    append("""<c r="$colRef" t="inlineStr"><is><t>$safeCell</t></is></c>""")
                }
                append("</row>")
            }
            append("</sheetData></worksheet>")
        }

        val entries = mapOf(
            "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>""",
            "_rels/.rels" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""",
            "xl/workbook.xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="$safeSheet" sheetId="1" r:id="rId1"/></sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""",
            "xl/worksheets/sheet1.xml" to sheetXml
        )

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            entries.forEach { (name, xml) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(xml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private fun colLetters(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.insert(0, ('A' + (n % 26)))
            n = (n / 26) - 1
        }
        return sb.toString()
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return listOf("")
        val result = mutableListOf<String>()
        val current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current.clear()
                current.append(candidate)
            } else {
                if (current.isNotEmpty()) result.add(current.toString())
                current.clear()
                current.append(word)
            }
        }
        if (current.isNotEmpty()) result.add(current.toString())
        return result
    }

    internal fun neutralizeFormula(value: String): String =
        if (value.isNotEmpty() && value[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) "'$value"
        else value

    internal fun csvSafe(value: String): String =
        "\"" + neutralizeFormula(value).replace("\"", "\"\"") + "\""

    internal fun jsonSafe(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) {
                    append(String.format(Locale.US, "\\u%04x", ch.code))
                } else {
                    append(ch)
                }
            }
        }
    }

    internal fun xmlSafe(value: String): String = buildString(value.length) {
        for (ch in value) {
            when {
                ch == '&' -> append("&amp;")
                ch == '<' -> append("&lt;")
                ch == '>' -> append("&gt;")
                ch == '"' -> append("&quot;")
                ch == '\'' -> append("&apos;")
                ch.code >= 0x20 || ch == '\t' || ch == '\n' || ch == '\r' -> append(ch)
            }
        }
    }
}
