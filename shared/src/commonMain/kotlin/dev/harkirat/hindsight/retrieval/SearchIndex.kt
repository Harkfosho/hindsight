package dev.harkirat.hindsight.retrieval

import kotlin.math.ln

enum class RetrievalMode {
    /** BM25 over stemmed terms only. */
    LEXICAL,

    /** Cosine similarity over embeddings only. */
    SEMANTIC,

    /** Reciprocal-rank fusion of LEXICAL and SEMANTIC. Falls back to LEXICAL when no vectors exist. */
    HYBRID,
}

/** A chunk ready to search: its stemmed terms and (optionally) its embedding. */
class IndexedChunk(
    val chunk: Chunk,
    val noteTitle: String,
    val terms: List<String>,
    val embedding: FloatArray?,
)

/** One search result. Ranks are 1-based positions in each ranked list, null when absent. */
data class SearchHit(
    val chunk: Chunk,
    val noteTitle: String,
    val score: Double,
    val lexicalRank: Int?,
    val semanticRank: Int?,
)

/**
 * An immutable snapshot of the searchable corpus. Brute-force search is deliberate: a personal
 * notes corpus is thousands of chunks at most, where a linear scan is a few milliseconds and needs
 * no approximate-nearest-neighbour structure to keep in sync.
 */
class SearchIndex(val chunks: List<IndexedChunk>) {
    private val documentFrequency: Map<String, Int>
    private val averageLength: Double

    init {
        val df = HashMap<String, Int>()
        chunks.forEach { indexed -> indexed.terms.toSet().forEach { df[it] = (df[it] ?: 0) + 1 } }
        documentFrequency = df
        averageLength = if (chunks.isEmpty()) 0.0 else chunks.sumOf { it.terms.size }.toDouble() / chunks.size
    }

    val isEmpty: Boolean get() = chunks.isEmpty()
    val hasEmbeddings: Boolean get() = chunks.any { it.embedding != null }

    /** Ranks chunks. [queryEmbedding] may be null, in which case semantic ranking is skipped. */
    fun search(query: String, queryEmbedding: FloatArray?, mode: RetrievalMode, limit: Int): List<SearchHit> {
        if (chunks.isEmpty() || limit <= 0) return emptyList()
        val lexical = if (mode != RetrievalMode.SEMANTIC) lexicalRanking(query) else emptyList()
        val semantic = if (mode != RetrievalMode.LEXICAL && queryEmbedding != null) semanticRanking(queryEmbedding) else emptyList()

        val lexicalRanks = lexical.withIndex().associate { (i, scored) -> scored.first to i + 1 }
        val semanticRanks = semantic.withIndex().associate { (i, scored) -> scored.first to i + 1 }

        val scored: List<Pair<Int, Double>> = when (mode) {
            RetrievalMode.LEXICAL -> lexical
            RetrievalMode.SEMANTIC -> semantic
            RetrievalMode.HYBRID -> fuse(lexical, semantic)
        }
        return scored.take(limit).map { (index, score) ->
            val indexed = chunks[index]
            SearchHit(indexed.chunk, indexed.noteTitle, score, lexicalRanks[index], semanticRanks[index])
        }
    }

    /** Best chunk per note, in rank order: what a "which notes match" question needs. */
    fun searchNotes(query: String, queryEmbedding: FloatArray?, mode: RetrievalMode, limit: Int): List<SearchHit> =
        search(query, queryEmbedding, mode, chunks.size)
            .distinctBy { it.chunk.noteId }
            .take(limit)

    private fun lexicalRanking(query: String): List<Pair<Int, Double>> {
        val queryTerms = Tokenizer.terms(query).distinct()
        if (queryTerms.isEmpty()) return emptyList()
        val n = chunks.size.toDouble()
        return chunks.indices.mapNotNull { index ->
            val terms = chunks[index].terms
            if (terms.isEmpty()) return@mapNotNull null
            val counts = terms.groupingBy { it }.eachCount()
            var score = 0.0
            for (term in queryTerms) {
                val tf = counts[term] ?: continue
                val df = documentFrequency[term] ?: continue
                val idf = ln(1.0 + (n - df + 0.5) / (df + 0.5))
                val norm = tf * (K1 + 1) / (tf + K1 * (1 - B + B * terms.size / averageLength))
                score += idf * norm
            }
            if (score > 0.0) index to score else null
        }.sortedWith(compareByDescending<Pair<Int, Double>> { it.second }.thenBy { it.first })
    }

    private fun semanticRanking(queryEmbedding: FloatArray): List<Pair<Int, Double>> =
        chunks.indices.mapNotNull { index ->
            val embedding = chunks[index].embedding ?: return@mapNotNull null
            index to Vectors.cosine(queryEmbedding, embedding)
        }.sortedWith(compareByDescending<Pair<Int, Double>> { it.second }.thenBy { it.first })

    /** Reciprocal-rank fusion: robust to the two scorers having incomparable scales. */
    private fun fuse(lexical: List<Pair<Int, Double>>, semantic: List<Pair<Int, Double>>): List<Pair<Int, Double>> {
        if (semantic.isEmpty()) return lexical
        val fused = HashMap<Int, Double>()
        lexical.take(FUSION_DEPTH).forEachIndexed { rank, (index, _) -> fused[index] = (fused[index] ?: 0.0) + 1.0 / (RRF_K + rank + 1) }
        semantic.take(FUSION_DEPTH).forEachIndexed { rank, (index, _) -> fused[index] = (fused[index] ?: 0.0) + 1.0 / (RRF_K + rank + 1) }
        return fused.entries.map { it.key to it.value }
            .sortedWith(compareByDescending<Pair<Int, Double>> { it.second }.thenBy { it.first })
    }

    companion object {
        val EMPTY: SearchIndex = SearchIndex(emptyList())
        private const val K1: Double = 1.2
        private const val B: Double = 0.75
        private const val RRF_K: Int = 60
        private const val FUSION_DEPTH: Int = 50
    }
}
