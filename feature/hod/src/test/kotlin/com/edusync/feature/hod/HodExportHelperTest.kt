package com.edusync.feature.hod

import com.edusync.feature.hod.common.HodExportHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class HodExportHelperTest {

    @Test
    fun csvSafe_neutralizesFormulaInjectionAndEscapesQuotes() {
        assertEquals("\"'=SUM(A1:A2)\"", HodExportHelper.csvSafe("=SUM(A1:A2)"))
        assertEquals("\"'+cmd|'/C calc'!A0\"", HodExportHelper.csvSafe("+cmd|'/C calc'!A0"))
        assertEquals("\"'-1+1\"", HodExportHelper.csvSafe("-1+1"))
        assertEquals("\"'@SUM(1,2)\"", HodExportHelper.csvSafe("@SUM(1,2)"))
        assertEquals("\"\"\"Quoted\"\" Value\"", HodExportHelper.csvSafe("\"Quoted\" Value"))
    }

    @Test
    fun jsonSafe_and_xmlSafe_escapeSpecialCharacters() {
        assertEquals("line1\\n\\\"quoted\\\"\\\\path", HodExportHelper.jsonSafe("line1\n\"quoted\"\\path"))
        assertEquals("A &amp; B &lt;1&gt; &quot;hi&quot; &apos;ok&apos;", HodExportHelper.xmlSafe("A & B <1> \"hi\" 'ok'"))
    }

    @Test
    fun renderSimpleXlsx_buildsValidSpreadsheetArchiveWithSafeCells() {
        val bytes = HodExportHelper.renderSimpleXlsx(
            sheetTitle = "CSE & AI",
            rows = listOf(
                listOf("Faculty", "Note"),
                listOf("Dr. Priya", "=HYPERLINK(\"http://bad\")")
            )
        )

        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                zis.closeEntry()
            }
        }

        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("_rels/.rels"))
        assertTrue(entries.containsKey("xl/workbook.xml"))
        assertTrue(entries.containsKey("xl/_rels/workbook.xml.rels"))
        assertTrue(entries.containsKey("xl/worksheets/sheet1.xml"))

        val sheetXml = entries.getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheetXml.contains("<t>Dr. Priya</t>"))
        assertTrue(sheetXml.contains("&apos;=HYPERLINK"))
    }
}
