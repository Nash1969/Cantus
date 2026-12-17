package com.cantus.player.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** What goes into the report (the four tick boxes on the Export sheet). */
data class ReportParts(
    val matched: Boolean = true, val notFound: Boolean = true, val sources: Boolean = true, val log: Boolean = true,
    /** Songs, albums, track lists, artists, duplicates, playlists, lyrics, folders, settings, storage, repairs, issues. */
    val library: Boolean = true,
    /** Every saved picture and what is missing. */
    val artwork: Boolean = true,
    /** Play counts and listening time per song, artist and album. */
    val listening: Boolean = true,
    /** Every play with its time (private: off unless you turn it on). */
    val history: Boolean = false,
    /** Full file paths (private: off unless you turn it on; otherwise only the file name). */
    val filePaths: Boolean = false,
)

/** One table in the report: a title, column names and rows. Becomes one Excel sheet or one PDF section. */
internal class Table(val title: String, val head: List<String>, val rows: List<List<String>>, /** Columns shown in the PDF (it has less room than Excel); null = all. */ val pdfCols: List<Int>? = null)

/**
 * "Song info report": which source each song's info came from, songs not found,
 * source status and the log. Saved as Excel (.xlsx) or PDF into Downloads/Cantus. Nothing is uploaded.
 */
object SongInfoReport {

    /** Builds the tables from what Cantus already knows. [checks] = latest Source health results. */
    private fun tables(songs: List<Song>, data: AppData, checks: Map<String, SourceCheck>, parts: ReportParts): List<Table> {
        val out = ArrayList<Table>()
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val matched = songs.filter { it.id in data.songInfo }
        out += Table("Summary", listOf("Item", "Value"), listOf(
            listOf("Report made", SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault()).format(Date())),
            listOf("Songs on the phone", songs.size.toString()),
            listOf("Songs with song info", matched.size.toString()),
        ) + listOf("MusicBrainz", "iTunes").map { src -> listOf("  from $src", matched.count { data.songInfo[it.id]?.source == src }.toString()) } + listOf(
            listOf("Picked by you", matched.count { data.songInfo[it.id]?.manual == true }.toString()),
            listOf("Not found", songs.count { it.id in data.notFound }.toString()),
            listOf("Not checked yet", songs.count { it.id !in data.songInfo && it.id !in data.notFound }.toString()),
        ))
        if (parts.matched) out += Table(
            "Matched songs",
            listOf("Song (file)", "Artist (file)", "Source", "Matched title", "Matched artists", "Album", "Year", "Match %", "Picked by you", "Checked", "File"),
            matched.sortedBy { it.title.lowercase() }.map { s ->
                val i = data.songInfo.getValue(s.id)
                listOf(s.title, s.artist, i.source, i.title, i.artists.joinToString(", "), i.releaseTitle.orEmpty(), i.releaseDate?.take(4).orEmpty(),
                    i.score.toString(), if (i.manual) "Yes" else "", day.format(Date(i.checkedAt)), s.path.substringAfterLast('/'))
            },
            pdfCols = listOf(0, 1, 2, 4, 5, 6, 7, 8),
        )
        if (parts.notFound) out += Table(
            "Not found", listOf("ID", "Song", "Artist", "Album", "Year", "Length", "File", "Why not found", "Best result", "Score", "Searches tried", "Sources"),
            songs.filter { it.id in data.notFound }.sortedBy { it.title.lowercase() }.map { s ->
                val a = data.matchLog[s.id]
                listOf(
                    s.id.toString(), s.title, s.artist, s.album.orEmpty(), s.year.takeIf { it > 0 }?.toString().orEmpty(), formatDuration(s.durationMs),
                    s.path.substringAfterLast('/'), a?.reason ?: "Not looked up since the report was added", a?.best.orEmpty(), a?.bestScore?.toString().orEmpty(),
                    a?.queries?.joinToString("; ").orEmpty(), a?.providers?.joinToString(", ").orEmpty(),
                )
            },
            pdfCols = listOf(1, 3, 5, 7, 8, 9),
        )
        if (parts.sources) {
            val s = data.settings
            val on = mapOf(
                SourceHealth.MUSICBRAINZ to s.songInfoEnabled, SourceHealth.ITUNES to (s.songInfoEnabled && s.useItunes),
                SourceHealth.COVERS to (s.songInfoEnabled && s.coverArt),
                SourceHealth.WIKIDATA to (s.songInfoEnabled && s.useWikidata), SourceHealth.WIKIPEDIA to (s.songInfoEnabled && s.useWikidata), SourceHealth.LRCLIB to true,
            )
            out += Table("Sources", listOf("Source", "Used", "Status", "Response", "Note"), SourceHealth.ALL.map { src ->
                val r = checks[src]
                listOf(src, "Yes (automatic)",
                    when { r == null -> "Not checked (open Source health to check)"; r.ok -> "Working"; else -> "Not working" },
                    if (r != null && r.ok) "${r.ms} ms" else "", r?.note.orEmpty())
            } + SourceHealth.UNAVAILABLE.map { (name, why) -> listOf(name, "No", "Not available", "", why) })
        }
        if (parts.log) {
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
            out += Table("Log", listOf("When", "Source", "What happened"), SourceLog.load().value.map { listOf(fmt.format(Date(it.at)), it.source, it.text) })
        }
        return out
    }

    /** Writes the report and returns where it was saved (or null if saving failed). */
    fun export(
        context: Context, songs: List<Song>, data: AppData, checks: Map<String, SourceCheck>, parts: ReportParts, pdf: Boolean,
        albums: List<com.cantus.player.ui.Album> = emptyList(), artists: List<com.cantus.player.ui.Artist> = emptyList(), folders: List<Folder> = emptyList(),
    ): Pair<Uri, String>? {
        val t = tables(songs, data, checks, parts).let { base ->
            // Summary first, then the full library report, then the original song-info sheets.
            val extra = LibraryReport.tables(context, songs, data, albums, artists, folders, parts)
            listOf(base.first()) + extra + base.drop(1)
        }
        val name = "cantus-song-info-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date()) + if (pdf) ".pdf" else ".xlsx"
        val mime = if (pdf) "application/pdf" else "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        return runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name); put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Cantus")
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
                context.contentResolver.openOutputStream(uri)!!.use { if (pdf) writePdf(it, t) else writeXlsx(it, t) }
                uri to "Downloads/Cantus/$name"
            } else {
                // Older Android: Cantus's own folder in Downloads (no extra permission needed).
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)!!
                val f = File(dir, name)
                f.outputStream().use { if (pdf) writePdf(it, t) else writeXlsx(it, t) }
                Uri.fromFile(f) to f.absolutePath
            }
        }.getOrNull()
    }

    // ---------------- Excel (.xlsx) ----------------
    // An .xlsx file is a zip of small XML files. Cantus writes them itself, so no extra library is needed.

    private fun esc(s: String) = buildString { for (c in s) when (c) {
        '&' -> append("&amp;"); '<' -> append("&lt;"); '>' -> append("&gt;"); '"' -> append("&quot;")
        else -> if (c.code < 0x20 && c != '\t' && c != '\n' && c != '\r') append(' ') else append(c)
    } }

    private fun col(i: Int): String { var n = i + 1; val sb = StringBuilder(); while (n > 0) { val r = (n - 1) % 26; sb.insert(0, 'A' + r); n = (n - 1) / 26 }; return sb.toString() }

    private fun writeXlsx(out: OutputStream, tables: List<Table>) {
        ZipOutputStream(out).use { z ->
            fun put(path: String, xml: String) { z.putNextEntry(ZipEntry(path)); z.write(xml.toByteArray(Charsets.UTF_8)); z.closeEntry() }
            put("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""" +
                tables.indices.joinToString("") { """<Override PartName="/xl/worksheets/sheet${it + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" } + "</Types>")
            put("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            put("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""" +
                tables.mapIndexed { i, t -> """<sheet name="${esc(t.title.take(31))}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""" }.joinToString("") + "</sheets></workbook>")
            put("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
                tables.indices.joinToString("") { """<Relationship Id="rId${it + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${it + 1}.xml"/>""" } +
                """<Relationship Id="rId${tables.size + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>""")
            // Style 1 = bold header row with a light purple fill.
            put("xl/styles.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts><fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FFE8DEF8"/></patternFill></fill></fills><borders count="1"><border/></borders><cellStyleXfs count="1"><xf/></cellStyleXfs><cellXfs count="2"><xf/><xf fontId="1" fillId="2" applyFont="1" applyFill="1"/></cellXfs></styleSheet>""")
            tables.forEachIndexed { i, t ->
                val sb = StringBuilder("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews><cols>""")
                t.head.indices.forEach { c ->
                    val w = (listOf(t.head[c]) + t.rows.map { it.getOrElse(c) { "" } }).maxOf { it.length }.coerceIn(8, 50) + 2
                    sb.append("""<col min="${c + 1}" max="${c + 1}" width="$w" customWidth="1"/>""")
                }
                sb.append("</cols><sheetData>")
                (listOf(t.head) + t.rows).forEachIndexed { r, row ->
                    sb.append("<row r=\"${r + 1}\">")
                    row.forEachIndexed { c, v ->
                        val ref = col(c) + (r + 1); val style = if (r == 0) " s=\"1\"" else ""
                        if (r > 0 && v.isNotEmpty() && v.length < 12 && v.all { it.isDigit() }) sb.append("<c r=\"$ref\"$style><v>$v</v></c>")
                        else sb.append("<c r=\"$ref\" t=\"inlineStr\"$style><is><t xml:space=\"preserve\">${esc(v)}</t></is></c>")
                    }
                    sb.append("</row>")
                }
                sb.append("</sheetData>")
                if (t.head.isNotEmpty()) sb.append("<autoFilter ref=\"A1:${col(t.head.size - 1)}${t.rows.size + 1}\"/>")
                sb.append("</worksheet>")
                put("xl/worksheets/sheet${i + 1}.xml", sb.toString())
            }
        }
    }

    // ---------------- PDF ----------------
    // Drawn with Android's own PdfDocument: A4 pages, a heading per table, rows that wrap onto new pages.

    private fun writePdf(out: OutputStream, tables: List<Table>) {
        val doc = PdfDocument()
        val w = 842; val h = 595; val margin = 32f // A4 sideways: more room for columns
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 18f; typeface = Typeface.DEFAULT_BOLD; color = Color.rgb(0x1D, 0x1B, 0x20) }
        val heading = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f; typeface = Typeface.DEFAULT_BOLD; color = Color.rgb(0x5B, 0x48, 0xB5) }
        val headCell = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 8f; typeface = Typeface.DEFAULT_BOLD; color = Color.rgb(0x1D, 0x1B, 0x20) }
        val cell = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 8f; color = Color.rgb(0x49, 0x45, 0x4F) }
        val band = Paint().apply { color = Color.rgb(0xE8, 0xDE, 0xF8) }
        val line = Paint().apply { color = Color.rgb(0xE6, 0xE0, 0xE9); strokeWidth = 0.5f }
        var pageNo = 0
        var page: PdfDocument.Page? = null
        var y = 0f
        fun newPage() {
            page?.let { doc.finishPage(it) }
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, pageNo).create())
            y = margin
            page!!.canvas.drawText("Cantus • Song info report • page $pageNo", margin, h - 18f, cell)
        }
        fun fit(text: String, width: Float, p: Paint): String {
            if (p.measureText(text) <= width) return text
            var t = text; while (t.isNotEmpty() && p.measureText("$t…") > width) t = t.dropLast(1)
            return "$t…"
        }
        newPage()
        page!!.canvas.drawText("Cantus — Song info report", margin, y + 18f, title); y += 34f
        val usable = w - 2 * margin
        for (t in tables) {
            if (y > h - 120) newPage()
            page!!.canvas.drawText(t.title + if (t.title != "Summary") "  (${t.rows.size})" else "", margin, y + 14f, heading); y += 24f
            val cols = t.pdfCols ?: t.head.indices.toList()
            val head = cols.map { t.head[it] }; val rows = t.rows.map { r -> cols.map { r.getOrElse(it) { "" } } }
            // Column widths: share the page by how long each column's text usually is, but never narrower than its heading.
            val weights = head.indices.map { c -> maxOf(head[c].length.toDouble() + 1, rows.take(200).map { it[c].length }.average().takeIf { !it.isNaN() } ?: 0.0).coerceIn(4.0, 30.0) }
            val widths = weights.map { (it / weights.sum() * usable).toFloat() }
            fun drawRow(row: List<String>, p: Paint, shaded: Boolean) {
                if (y > h - 50) { newPage() }
                val c = page!!.canvas
                if (shaded) c.drawRect(margin, y, w - margin, y + 14f, band)
                var x = margin
                row.forEachIndexed { i, v -> c.drawText(fit(v, widths[i] - 4f, p), x + 2f, y + 10f, p); x += widths[i] }
                c.drawLine(margin, y + 14f, w - margin, y + 14f, line)
                y += 14f
            }
            drawRow(head, headCell, true)
            if (rows.isEmpty()) drawRow(listOf("Nothing here") + List(head.size - 1) { "" }, cell, false)
            rows.forEach { r ->
                if (y > h - 50) { newPage(); drawRow(head, headCell, true) }
                drawRow(r, cell, false)
            }
            y += 18f
        }
        page?.let { doc.finishPage(it) }
        doc.writeTo(out)
        doc.close()
    }
}
