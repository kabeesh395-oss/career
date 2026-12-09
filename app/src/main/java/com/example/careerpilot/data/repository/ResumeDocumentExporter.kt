package com.example.careerpilot.data.repository

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ResumeDocumentExporter {
    fun writePdf(output: OutputStream, resumeText: String) {
        val document = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK
            textSize = 10.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val pageWidth = 595
        val pageHeight = 842
        val margin = 44f
        val lineHeight = 16f
        val contentWidth = pageWidth - margin * 2
        val lines = resumeText.lines().flatMap { wrapLine(it, paint, contentWidth) }
        var pageNumber = 1
        var page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var y = margin + paint.textSize

        lines.forEach { line ->
            if (y > pageHeight - margin) {
                document.finishPage(page)
                pageNumber += 1
                page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                y = margin + paint.textSize
            }
            page.canvas.drawText(line, margin, y, paint)
            y += lineHeight
        }
        document.finishPage(page)
        try {
            document.writeTo(output)
        } finally {
            document.close()
        }
    }

    fun createDocxBytes(resumeText: String): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.writeEntry("[Content_Types].xml", """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                  <Default Extension="xml" ContentType="application/xml"/>
                  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
                </Types>
            """.trimIndent())
            zip.writeEntry("_rels/.rels", """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
                </Relationships>
            """.trimIndent())
            val paragraphs = resumeText.lines().joinToString("") { line ->
                "<w:p><w:r><w:t xml:space=\"preserve\">${escapeXml(line)}</w:t></w:r></w:p>"
            }
            zip.writeEntry("word/document.xml", """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                  <w:body>$paragraphs
                    <w:sectPr>
                      <w:pgSz w:w="11906" w:h="16838"/>
                      <w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134"/>
                    </w:sectPr>
                  </w:body>
                </w:document>
            """.trimIndent())
        }
        return output.toByteArray()
    }

    private fun ZipOutputStream.writeEntry(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun escapeXml(value: String): String = value.filter { it == '\t' || it == '\n' || it == '\r' || it >= ' ' }
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun wrapLine(line: String, paint: Paint, maxWidth: Float): List<String> =
        wrapTextLine(
            line = line,
            maxWidth = maxWidth,
            measureText = { value -> paint.measureText(value) },
            breakText = { value, width -> paint.breakText(value, true, width, null) }
        )
}

internal fun wrapTextLine(
    line: String,
    maxWidth: Float,
    measureText: (String) -> Float,
    breakText: (String, Float) -> Int
): List<String> {
    require(maxWidth > 0f) { "Maximum line width must be positive." }
    if (line.isEmpty()) return listOf("")
    val result = mutableListOf<String>()
    var current = StringBuilder()
    line.split(Regex("\\s+")).forEach { word ->
        val candidate = if (current.isEmpty()) word else "${current} $word"
        if (measureText(candidate) <= maxWidth) {
            current = StringBuilder(candidate)
        } else {
            if (current.isNotEmpty()) {
                result += current.toString()
                current = StringBuilder()
            }
            var remainder = word
            while (measureText(remainder) > maxWidth) {
                val count = breakText(remainder, maxWidth).coerceIn(1, remainder.length)
                result += remainder.substring(0, count)
                remainder = remainder.substring(count)
            }
            current.append(remainder)
        }
    }
    if (current.isNotEmpty()) result += current.toString()
    return result
}
}
