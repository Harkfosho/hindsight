package dev.harkirat.hindsight

import dev.harkirat.hindsight.notes.Note
import dev.harkirat.hindsight.retrieval.Chunk
import dev.harkirat.hindsight.retrieval.Chunker
import dev.harkirat.hindsight.retrieval.EmbeddingProvider
import dev.harkirat.hindsight.retrieval.HashingEmbedder
import dev.harkirat.hindsight.retrieval.IndexedChunk
import dev.harkirat.hindsight.retrieval.RetrievalMode
import dev.harkirat.hindsight.retrieval.SearchIndex
import dev.harkirat.hindsight.retrieval.Tokenizer
import dev.harkirat.hindsight.retrieval.Vectors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TokenizerTest {
    @Test
    fun dropsStopWordsAndStems() {
        assertEquals(listOf("decid", "mov"), Tokenizer.terms("What did I decide about the move?"))
        assertEquals(Tokenizer.terms("decided moving"), Tokenizer.terms("decide moves"))
    }

    @Test
    fun keepsNumbersAndJoinsApostrophes() {
        assertEquals(listOf("rent", "2", "350"), Tokenizer.terms("Rent: $2,350"))
        assertEquals(listOf("sister"), Tokenizer.terms("my sister's"))
    }
}

class ChunkerTest {
    private fun note(body: String) = Note("n", "Title", body, 0, 0)

    @Test
    fun keepsShortNoteInOneChunk() {
        val chunks = Chunker().chunk(note("First paragraph.\n\nSecond paragraph."))
        assertEquals(1, chunks.size)
        assertEquals("First paragraph.\nSecond paragraph.", chunks.single().text)
        assertEquals("n#0", chunks.single().id)
    }

    @Test
    fun splitsLongBodiesOnParagraphsAndSentences() {
        val sentence = "This sentence has exactly fifty characters in it. "
        val body = sentence.repeat(6).trim() + "\n\n" + "Short tail."
        val chunks = Chunker(maxChars = 120).chunk(note(body))
        assertTrue(chunks.all { it.text.length <= 120 }, "every chunk fits: ${chunks.map { it.text.length }}")
        assertEquals(chunks.indices.toList(), chunks.map { it.ordinal })
        assertTrue(chunks.last().text.endsWith("Short tail."))
    }

    @Test
    fun emptyBodyFallsBackToTitle() {
        assertEquals("Title", Chunker().chunk(note("   ")).single().text)
    }
}

class SearchIndexTest {
    private val embedder: EmbeddingProvider = HashingEmbedder(128)

    private fun index(vararg texts: Pair<String, String>, withEmbeddings: Boolean = true): SearchIndex =
        SearchIndex(
            texts.mapIndexed { i, (title, text) ->
                IndexedChunk(
                    Chunk("c$i", "note$i", 0, text),
                    title,
                    Tokenizer.terms("$title\n$text"),
                    if (withEmbeddings) embedder.embed("$title\n$text") else null,
                )
            },
        )

    private val corpus = arrayOf(
        "Apartment" to "We decided to take the smaller place. Rent is 2350.",
        "Running" to "Long run of nine miles, knee felt fine.",
        "Recipes" to "Dal with garlic and cumin.",
    )

    @Test
    fun lexicalRanksTheMatchingChunkFirst() {
        val hits = index(*corpus).search("what rent did we decide", null, RetrievalMode.LEXICAL, 3)
        assertEquals("note0", hits.first().chunk.noteId)
        assertEquals(1, hits.first().lexicalRank)
        assertTrue(hits.none { it.chunk.noteId == "note2" }, "no term overlap means no lexical hit")
    }

    @Test
    fun hybridFallsBackToLexicalWithoutVectors() {
        val idx = index(*corpus, withEmbeddings = false)
        val hybrid = idx.search("knee", null, RetrievalMode.HYBRID, 3)
        val lexical = idx.search("knee", null, RetrievalMode.LEXICAL, 3)
        assertEquals(lexical, hybrid)
    }

    @Test
    fun hybridFusesBothRankings() {
        val idx = index(*corpus)
        val query = "garlic cumin"
        val hits = idx.search(query, embedder.embed(query), RetrievalMode.HYBRID, 3)
        assertEquals("note2", hits.first().chunk.noteId)
        assertEquals(1, hits.first().lexicalRank)
        assertEquals(1, hits.first().semanticRank)
    }

    @Test
    fun searchNotesReturnsOneHitPerNote() {
        val idx = SearchIndex(
            listOf(
                IndexedChunk(Chunk("a#0", "a", 0, "garden tomatoes"), "Garden", Tokenizer.terms("garden tomatoes"), null),
                IndexedChunk(Chunk("a#1", "a", 1, "garden beans"), "Garden", Tokenizer.terms("garden beans"), null),
                IndexedChunk(Chunk("b#0", "b", 0, "garden hose"), "Chores", Tokenizer.terms("garden hose"), null),
            ),
        )
        assertEquals(listOf("a", "b"), idx.searchNotes("garden", null, RetrievalMode.LEXICAL, 5).map { it.chunk.noteId })
    }

    @Test
    fun emptyIndexAndQueryReturnNothing() {
        assertTrue(SearchIndex.EMPTY.search("anything", null, RetrievalMode.HYBRID, 5).isEmpty())
        assertTrue(index(*corpus).search("the of and", null, RetrievalMode.LEXICAL, 5).isEmpty())
    }

    @Test
    fun cosineHandlesMismatchedAndZeroVectors() {
        assertEquals(0.0, Vectors.cosine(floatArrayOf(1f), floatArrayOf(1f, 0f)))
        assertEquals(0.0, Vectors.cosine(floatArrayOf(0f, 0f), floatArrayOf(1f, 0f)))
        assertEquals(1.0, Vectors.cosine(floatArrayOf(2f, 0f), floatArrayOf(1f, 0f)), 1e-9)
        assertNull(HashingEmbedder().embed("the and of"))
    }
}
