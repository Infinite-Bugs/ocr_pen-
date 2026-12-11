package com.infinitebugs.ocrpen.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextChunkerTest {

    @Test
    fun blankText_givesNoChunks() {
        assertTrue(TextChunker.chunk("", 100).isEmpty())
        assertTrue(TextChunker.chunk("  \n\t ", 100).isEmpty())
    }

    @Test
    fun shortText_isOneTrimmedChunk() {
        assertEquals(listOf("Hello world."), TextChunker.chunk("  Hello world.  ", 100))
    }

    @Test
    fun breaksAfterSentenceWhenPossible() {
        val text = "First sentence here. Second sentence follows. Third one ends."
        val chunks = TextChunker.chunk(text, 30)
        assertEquals(listOf("First sentence here.", "Second sentence follows.", "Third one ends."), chunks)
    }

    @Test
    fun breaksAtWhitespaceWhenNoSentenceEnd() {
        val chunks = TextChunker.chunk("alpha beta gamma delta epsilon", 12)
        assertEquals(listOf("alpha beta", "gamma delta", "epsilon"), chunks)
    }

    @Test
    fun hardCutsAWordLongerThanTheLimit() {
        val chunks = TextChunker.chunk("abcdefghij", 4)
        assertEquals(listOf("abcd", "efgh", "ij"), chunks)
    }

    @Test
    fun neverExceedsLimit_andKeepsAllWords() {
        val text = (1..400).joinToString(" ") { "word$it" }
        val chunks = TextChunker.chunk(text, 100)
        assertTrue(chunks.all { it.length <= 100 })
        assertEquals(text, chunks.joinToString(" "))
    }

    @Test
    fun doesNotSplitSurrogatePair() {
        val emoji = "😀" // one code point, two chars
        val chunks = TextChunker.chunk(emoji.repeat(5), 3)
        assertTrue(chunks.all { it.length % 2 == 0 })
        assertEquals(emoji.repeat(5), chunks.joinToString(""))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonPositiveLimit() {
        TextChunker.chunk("text", 0)
    }
}
