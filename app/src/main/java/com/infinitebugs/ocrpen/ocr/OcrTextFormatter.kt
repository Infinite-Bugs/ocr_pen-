package com.infinitebugs.ocrpen.ocr

/** Turns raw recognizer output into the text shown in the editable box. */
object OcrTextFormatter {

    private val blankLineRun = Regex("\n{3,}")

    /**
     * Normalises line endings, trims trailing spaces and collapses long runs of blank lines.
     * If nothing is left, returns [noTextMessage] so the text box is never left blank.
     */
    fun format(raw: String?, noTextMessage: String): String {
        val cleaned = raw.orEmpty()
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lineSequence()
            .joinToString("\n") { it.trimEnd() }
            .replace(blankLineRun, "\n\n")
            .trim()
        return cleaned.ifEmpty { noTextMessage }
    }
}
