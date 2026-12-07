package dev.harkirat.hindsight.retrieval

import kotlin.math.sqrt

/**
 * Turns text into a vector. Implemented per platform: Apple's NaturalLanguage sentence embedding
 * on iOS/macOS (Swift), and [HashingEmbedder] for tests, CI and as a fallback.
 *
 * Called synchronously from background threads; implementations must be thread-safe.
 */
interface EmbeddingProvider {
    /** Identifies the model and revision; stored with each vector so a model change triggers re-embedding. */
    val modelId: String

    /** Returns null when this text cannot be embedded (e.g. unsupported language or model unavailable). */
    fun embed(text: String): FloatArray?
}

/** Used when no embedding model is available: retrieval falls back to BM25 only. */
object NoEmbeddings : EmbeddingProvider {
    override val modelId: String = "none"
    override fun embed(text: String): FloatArray? = null
}

/**
 * A deterministic lexical embedder: feature-hashes stemmed terms and character trigrams into a
 * fixed-size vector. It has no notion of synonyms, so it is a *baseline*: it makes tests and CI
 * reproducible without a neural model, and the eval reports it separately from the real embedder.
 */
class HashingEmbedder(private val dimension: Int = 256) : EmbeddingProvider {
    override val modelId: String = "hashing-v1-$dimension"

    override fun embed(text: String): FloatArray? {
        val terms = Tokenizer.terms(text)
        if (terms.isEmpty()) return null
        val vector = FloatArray(dimension)
        for (term in terms) {
            add(vector, term, 1.0f)
            val padded = "#$term#"
            for (i in 0..padded.length - 3) add(vector, padded.substring(i, i + 3), 0.3f)
        }
        return Vectors.normalized(vector)
    }

    private fun add(vector: FloatArray, feature: String, weight: Float) {
        val hash = fnv1a(feature)
        val index = ((hash shr 1) % dimension.toUInt()).toInt()
        val sign = if (hash and 1u == 0u) 1f else -1f
        vector[index] += sign * weight
    }

    private fun fnv1a(value: String): UInt {
        var hash = 2166136261u
        for (char in value) {
            hash = hash xor char.code.toUInt()
            hash *= 16777619u
        }
        return hash
    }
}

object Vectors {
    fun normalized(vector: FloatArray): FloatArray {
        var sum = 0.0
        for (v in vector) sum += v * v
        val norm = sqrt(sum)
        if (norm == 0.0) return vector
        return FloatArray(vector.size) { (vector[it] / norm).toFloat() }
    }

    /** Cosine similarity; returns 0 for mismatched dimensions so a stale vector never crashes search. */
    fun cosine(a: FloatArray, b: FloatArray): Double {
        if (a.size != b.size || a.isEmpty()) return 0.0
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        if (na == 0.0 || nb == 0.0) return 0.0
        return dot / (sqrt(na) * sqrt(nb))
    }
}
