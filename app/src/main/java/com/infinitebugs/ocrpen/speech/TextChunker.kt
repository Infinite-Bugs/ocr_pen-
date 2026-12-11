package com.infinitebugs.ocrpen.speech

/**
 * Splits text into pieces no longer than the text-to-speech engine accepts
 * (see TextToSpeech.getMaxSpeechInputLength), preferring to break after a sentence,
 * then at whitespace, and only as a last resort in the middle of a word.
 */
object TextChunker {

    fun chunk(text: String, maxLength: Int): List<String> {
        require(maxLength > 0) { "maxLength must be positive" }
        var rest = text.trim()
        if (rest.isEmpty()) return emptyList()

        val chunks = mutableListOf<String>()
        while (rest.length > maxLength) {
            val cut = findCut(rest, maxLength)
            val head = rest.substring(0, cut).trim()
            if (head.isNotEmpty()) chunks += head
            rest = rest.substring(cut).trimStart()
        }
        if (rest.isNotEmpty()) chunks += rest
        return chunks
    }

    /** Index at which to cut [s] (which is longer than [max]); always in 1..max. */
    private fun findCut(s: String, max: Int): Int {
        val minSentenceCut = max / 2

        // 1. After sentence-ending punctuation or a line break, as late as possible.
        for (i in max downTo maxOf(1, minSentenceCut)) {
            val before = s[i - 1]
            val endsSentence = before == '.' || before == '!' || before == '?' || before == '\n'
            if (endsSentence && (i == s.length || s[i].isWhitespace())) return i
        }
        // 2. At whitespace, as late as possible.
        for (i in max downTo 1) {
            if (s[i].isWhitespace()) return i
        }
        // 3. Hard cut, without splitting a surrogate pair.
        return if (max > 1 && Character.isHighSurrogate(s[max - 1])) max - 1 else max
    }
}
