package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import com.example.model.ImportedTaskDraft
import com.example.model.TaskRecurrence
import com.example.util.TaskSorting
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

data class ExcelImportResult(
    val fileName: String,
    val tasks: List<ImportedTaskDraft>,
    val skippedRows: Int,
    val duplicateCount: Int = 0
)

object ExcelTaskImporter {

    private val TITLE_HEADERS = setOf(
        "task", "task name", "title", "name", "item", "activity", "description", "work", "subject", "particulars"
    )
    private val DEADLINE_HEADERS = setOf(
        "deadline", "due", "due date", "due_date", "date", "target date", "target", "time", "schedule"
    )
    private val TYPE_HEADERS = setOf(
        "type", "repeat", "recurrence", "frequency", "mode", "task type", "repeat/single", "single/repeat"
    )
    private val NOTE_HEADERS = setOf(
        "note", "notes", "remark", "remarks", "follow up", "followup", "comment", "comments"
    )

    private val DATE_FORMATS = listOf(
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd HH:mm",
        "yyyy-MM-dd h:mm a",
        "yyyy-MM-dd",
        "dd/MM/yyyy HH:mm",
        "dd/MM/yyyy h:mm a",
        "dd/MM/yyyy",
        "dd-MM-yyyy HH:mm",
        "dd-MM-yyyy h:mm a",
        "dd-MM-yyyy",
        "dd.MM.yyyy",
        "dd MMM yyyy HH:mm",
        "dd MMM yyyy h:mm a",
        "dd MMM yyyy",
        "d MMM yyyy",
        "MMM d, yyyy h:mm a",
        "MMM d, yyyy",
        "MMM dd, yyyy"
    )

    fun importFromUri(context: Context, uri: Uri): Result<ExcelImportResult> = try {
        val fileName = queryDisplayName(context, uri) ?: "tasks.xlsx"
        val lowerName = fileName.lowercase(Locale.US)
        if (lowerName.endsWith(".xls")) {
            return Result.failure(
                IllegalArgumentException(
                    "Legacy .xls format is not supported. Please save your Excel file as .xlsx or .csv and upload again."
                )
            )
        }

        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            BufferedInputStream(input).readBytes()
        } ?: return Result.failure(IllegalArgumentException("Could not open the selected file."))

        if (bytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("The selected file is empty."))
        }

        val isZipXlsx = bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte()

        val rows = if (isZipXlsx || lowerName.endsWith(".xlsx")) {
            parseXlsxRows(bytes)
        } else {
            parseCsvRows(bytes.toString(Charsets.UTF_8))
        }

        if (rows.isEmpty()) {
            return Result.failure(IllegalArgumentException("No rows found in '$fileName'."))
        }

        val result = mapRowsToDrafts(fileName, rows)
        if (result.tasks.isEmpty()) {
            return Result.failure(
                IllegalArgumentException(
                    "No valid tasks found. Add columns like 'Task Name', 'Deadline', and optional 'Type' (Single/Repeat)."
                )
            )
        }
        Result.success(result)
    } catch (e: Exception) {
        Result.failure(
            IllegalArgumentException(e.localizedMessage ?: "Failed to read Excel file.")
        )
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseXlsxRows(xlsxBytes: ByteArray): List<List<String>> {
        var sharedStringsXml: ByteArray? = null
        var firstSheetXml: ByteArray? = null
        var workbookXml: ByteArray? = null
        var relsXml: ByteArray? = null
        val sheetEntries = mutableMapOf<String, ByteArray>()

        ZipInputStream(ByteArrayInputStream(xlsxBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val entryName = entry.name.replace('\\', '/')
                if (!entry.isDirectory) {
                    when {
                        entryName.equals("xl/sharedStrings.xml", ignoreCase = true) -> {
                            sharedStringsXml = readEntryBytes(zis)
                        }
                        entryName.equals("xl/workbook.xml", ignoreCase = true) -> {
                            workbookXml = readEntryBytes(zis)
                        }
                        entryName.equals("xl/_rels/workbook.xml.rels", ignoreCase = true) -> {
                            relsXml = readEntryBytes(zis)
                        }
                        entryName.startsWith("xl/worksheets/sheet", ignoreCase = true) &&
                            entryName.endsWith(".xml", ignoreCase = true) -> {
                            val data = readEntryBytes(zis)
                            sheetEntries[entryName] = data
                            if (firstSheetXml == null || entryName.endsWith("sheet1.xml", ignoreCase = true)) {
                                firstSheetXml = data
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val resolvedSheetBytes = resolveFirstSheetBytes(workbookXml, relsXml, sheetEntries) ?: firstSheetXml
            ?: throw IllegalArgumentException("This .xlsx file does not contain a worksheet.")

        val sharedStrings = sharedStringsXml?.let { parseSharedStrings(it) } ?: emptyList()
        return parseWorksheetXml(resolvedSheetBytes, sharedStrings)
    }

    private fun readEntryBytes(zis: ZipInputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val read = zis.read(buf)
            if (read <= 0) break
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun resolveFirstSheetBytes(
        workbookXml: ByteArray?,
        relsXml: ByteArray?,
        sheets: Map<String, ByteArray>
    ): ByteArray? {
        if (workbookXml == null || relsXml == null) return null
        return try {
            var firstRid: String? = null
            val wbParser = Xml.newPullParser()
            wbParser.setInput(ByteArrayInputStream(workbookXml), "UTF-8")
            var event = wbParser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && wbParser.name.endsWith("sheet")) {
                    for (i in 0 until wbParser.attributeCount) {
                        val attrName = wbParser.getAttributeName(i)
                        if (attrName == "id" || attrName.endsWith(":id")) {
                            firstRid = wbParser.getAttributeValue(i)
                            break
                        }
                    }
                    if (firstRid != null) break
                }
                event = wbParser.next()
            }
            if (firstRid == null) return null

            val relParser = Xml.newPullParser()
            relParser.setInput(ByteArrayInputStream(relsXml), "UTF-8")
            event = relParser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && relParser.name.endsWith("Relationship")) {
                    val id = relParser.getAttributeValue(null, "Id")
                    val target = relParser.getAttributeValue(null, "Target")
                    if (id == firstRid && !target.isNullOrBlank()) {
                        val normalized = target.trimStart('/').let {
                            if (it.startsWith("xl/")) it else "xl/$it"
                        }
                        return sheets[normalized]
                    }
                }
                event = relParser.next()
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        var inSi = false
        var inText = false
        val current = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name
                    if (name == "si") {
                        inSi = true
                        current.setLength(0)
                    } else if (inSi && name == "t") {
                        inText = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inSi && inText) current.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    val name = parser.name
                    if (name == "t") {
                        inText = false
                    } else if (name == "si") {
                        list.add(current.toString())
                        inSi = false
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseWorksheetXml(
        sheetBytes: ByteArray,
        sharedStrings: List<String>
    ): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(sheetBytes), "UTF-8")

        var currentRow = mutableListOf<String>()
        var currentCellType: String? = null
        var currentCellColIndex = 0
        var inValue = false
        var inInlineText = false
        val cellBuffer = StringBuilder()
        var inRow = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> {
                            inRow = true
                            currentRow = mutableListOf()
                        }
                        "c" -> {
                            val cellRef = parser.getAttributeValue(null, "r")
                            currentCellType = parser.getAttributeValue(null, "t")
                            currentCellColIndex = cellRefToColumnIndex(cellRef, currentRow.size)
                            cellBuffer.setLength(0)
                        }
                        "v" -> inValue = true
                        "t" -> if (currentCellType == "inlineStr") inInlineText = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inValue || inInlineText) cellBuffer.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "v" -> inValue = false
                        "t" -> inInlineText = false
                        "c" -> {
                            val raw = cellBuffer.toString().trim()
                            val resolved = when (currentCellType) {
                                "s" -> raw.toIntOrNull()?.let { idx ->
                                    sharedStrings.getOrNull(idx).orEmpty()
                                }.orEmpty()
                                else -> raw
                            }.trim()
                            while (currentRow.size < currentCellColIndex) {
                                currentRow.add("")
                            }
                            if (currentCellColIndex == currentRow.size) {
                                currentRow.add(resolved)
                            } else {
                                currentRow[currentCellColIndex] = resolved
                            }
                            currentCellType = null
                        }
                        "row" -> {
                            if (inRow && currentRow.any { it.isNotBlank() }) {
                                rows.add(currentRow)
                            }
                            inRow = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun cellRefToColumnIndex(cellRef: String?, fallback: Int): Int {
        if (cellRef.isNullOrBlank()) return fallback
        var col = 0
        var hasLetter = false
        for (ch in cellRef) {
            if (ch.isLetter()) {
                hasLetter = true
                col = col * 26 + (ch.uppercaseChar() - 'A' + 1)
            } else {
                break
            }
        }
        return if (hasLetter && col > 0) col - 1 else fallback
    }

    private fun parseCsvRows(rawText: String): List<List<String>> {
        val text = rawText.removePrefix("\uFEFF")
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < text.length && text[i + 1] == '"') {
                            field.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        field.append(c)
                    }
                }
                c == '"' -> inQuotes = true
                c == ',' || c == ';' -> {
                    currentRow.add(field.toString().trim())
                    field.setLength(0)
                }
                c == '\n' -> {
                    currentRow.add(field.toString().trim())
                    field.setLength(0)
                    if (currentRow.any { it.isNotBlank() }) rows.add(currentRow.toList())
                    currentRow.clear()
                }
                c == '\r' -> Unit
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString().trim())
            if (currentRow.any { it.isNotBlank() }) rows.add(currentRow.toList())
        }
        return rows
    }

    private fun mapRowsToDrafts(fileName: String, rows: List<List<String>>): ExcelImportResult {
        val firstRow = rows.first()
        val normalizedHeader = firstRow.map { it.trim().lowercase(Locale.US) }

        var titleCol = normalizedHeader.indexOfFirst { it in TITLE_HEADERS }
        var deadlineCol = normalizedHeader.indexOfFirst { it in DEADLINE_HEADERS }
        var typeCol = normalizedHeader.indexOfFirst { it in TYPE_HEADERS }
        var noteCol = normalizedHeader.indexOfFirst { it in NOTE_HEADERS }

        val hasHeaderRow = titleCol >= 0 || deadlineCol >= 0 || typeCol >= 0 || noteCol >= 0
        val dataRows = if (hasHeaderRow) rows.drop(1) else rows

        if (titleCol < 0) titleCol = 0
        if (deadlineCol < 0) deadlineCol = 1
        if (typeCol < 0 && !hasHeaderRow && firstRow.size >= 3) typeCol = 2
        if (noteCol < 0 && !hasHeaderRow && firstRow.size >= 4) noteCol = 3

        val drafts = mutableListOf<ImportedTaskDraft>()
        var skipped = 0
        val now = System.currentTimeMillis()

        dataRows.forEach { row ->
            val title = row.getOrNull(titleCol)?.trim()?.take(200).orEmpty()
            if (title.isEmpty()) {
                skipped++
                return@forEach
            }
            val rawDeadline = row.getOrNull(deadlineCol)?.trim().orEmpty()
            val (deadlineLabel, deadlineEpochMs) = parseExcelDeadline(rawDeadline, now)
            val rawType = if (typeCol >= 0) row.getOrNull(typeCol)?.trim() else null
            val recurrence = parseRecurrence(rawType)
            val note = if (noteCol >= 0) row.getOrNull(noteCol)?.trim()?.take(500).orEmpty() else ""

            drafts.add(
                ImportedTaskDraft(
                    title = title,
                    deadlineLabel = deadlineLabel,
                    deadlineEpochMs = deadlineEpochMs,
                    recurrence = recurrence,
                    followUpNote = note
                )
            )
        }

        val (sortedUnique, duplicateCount) = TaskSorting.dedupeAndSortDrafts(drafts, now)
        return ExcelImportResult(
            fileName = fileName,
            tasks = sortedUnique,
            skippedRows = skipped,
            duplicateCount = duplicateCount
        )
    }

    private fun parseRecurrence(raw: String?): TaskRecurrence {
        val lower = raw?.trim()?.lowercase(Locale.US).orEmpty()
        return when {
            "repeat" in lower || "daily" in lower || "recurr" in lower ||
                "workday" in lower || "working" in lower || lower == "yes" || lower == "r" ->
                TaskRecurrence.REPEAT
            else -> TaskRecurrence.SINGLE
        }
    }

    private fun parseExcelDeadline(raw: String, nowMs: Long): Pair<String, Long> {
        if (raw.isBlank()) {
            val defaultCal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 17)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= nowMs) add(Calendar.DAY_OF_YEAR, 1)
            }
            val label = SimpleDateFormat("EEE, MMM d, h:mm a", Locale.US).format(defaultCal.time)
            return label to defaultCal.timeInMillis
        }

        // Check Excel serial date number (e.g. 46375 or 46375.70833)
        val serial = raw.toDoubleOrNull()
        if (serial != null && serial in 20000.0..80000.0) {
            val wholeDays = serial.toLong()
            val dayFraction = serial - wholeDays
            val epochBaseCal = Calendar.getInstance().apply {
                clear()
                set(1899, Calendar.DECEMBER, 30, 0, 0, 0)
            }
            val ms = epochBaseCal.timeInMillis +
                TimeUnit.DAYS.toMillis(wholeDays) +
                (dayFraction * TimeUnit.DAYS.toMillis(1)).toLong()
            val hasTime = dayFraction > 0.0001
            val finalCal = Calendar.getInstance().apply {
                timeInMillis = ms
                if (!hasTime) {
                    set(Calendar.HOUR_OF_DAY, 17)
                    set(Calendar.MINUTE, 0)
                }
            }
            val fmt = if (hasTime) "EEE, MMM d, h:mm a" else "EEE, MMM d, 5:00 PM"
            return SimpleDateFormat(fmt, Locale.US).format(finalCal.time) to finalCal.timeInMillis
        }

        // Try standard explicit date/time formats
        for (pattern in DATE_FORMATS) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
                val parsedDate = sdf.parse(raw) ?: continue
                val cal = Calendar.getInstance().apply {
                    time = parsedDate
                    if (!pattern.contains("H") && !pattern.contains("h")) {
                        set(Calendar.HOUR_OF_DAY, 17)
                        set(Calendar.MINUTE, 0)
                    }
                }
                val label = SimpleDateFormat("EEE, MMM d, h:mm a", Locale.US).format(cal.time)
                return label to cal.timeInMillis
            } catch (_: Exception) {
                // try next pattern
            }
        }

        // Fallback: preserve readable label and place 4 hours from now
        val lower = raw.lowercase(Locale.US)
        val fallbackMs = when {
            "tomorrow" in lower -> nowMs + TimeUnit.HOURS.toMillis(24)
            "next week" in lower -> nowMs + TimeUnit.DAYS.toMillis(7)
            else -> nowMs + TimeUnit.HOURS.toMillis(4)
        }
        return raw.take(120) to fallbackMs
    }
}
