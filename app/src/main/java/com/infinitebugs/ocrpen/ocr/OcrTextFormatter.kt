package com.infinitebugs.ocrpen.ocr

/** Turns raw recognizer output into the text shown in the editable box. */
object OcrTextFormatter {

    private val blankLineRun = Regex("\n{3,}")

    /**
     * Normalises line endings, trims trailing spaces and collapses long runs of blank lines.
     * Returns an empty string when nothing is left. The caller shows "No text found" separately so
     * the placeholder is never in the editable box, where Copy and Read aloud would act on it.
     */
    fun format(raw: String?): String {
        val cleaned = raw.orEmpty()
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lineSequence()
            .joinToString("\n") { it.trimEnd() }
            .replace(blankLineRun, "\n\n")
            .trim()
        return cleaned
    }
}
