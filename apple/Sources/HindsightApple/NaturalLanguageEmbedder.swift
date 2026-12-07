import Foundation
import NaturalLanguage
import Shared

/// The shared core's `EmbeddingProvider`, implemented with Apple's on-device sentence embedding.
///
/// `NLEmbedding` is not documented as thread-safe and the core calls `embed` from background
/// threads, so calls are serialised with a lock. Vectors are computed on device; nothing is sent anywhere.
public final class NaturalLanguageEmbedder: NSObject, EmbeddingProvider, @unchecked Sendable {
    private let embedding: NLEmbedding?
    private let lock = NSLock()
    public let modelId: String

    public init(language: NLLanguage = .english) {
        let embedding = NLEmbedding.sentenceEmbedding(for: language)
        self.embedding = embedding
        self.modelId = embedding.map { "nl-sentence-\(language.rawValue)-r\($0.revision)-d\($0.dimension)" } ?? "none"
    }

    /// False when the sentence-embedding asset isn't on this device; search then uses BM25 only.
    public var isAvailable: Bool { embedding != nil }

    public func embed(text: String) -> KotlinFloatArray? {
        guard let embedding else { return nil }
        let vector: [Double]? = lock.withLock { embedding.vector(for: text) }
        guard let vector else { return nil }
        return Self.kotlinArray(vector)
    }

    static func kotlinArray(_ vector: [Double]) -> KotlinFloatArray {
        let array = KotlinFloatArray(size: Int32(vector.count))
        for (index, value) in vector.enumerated() {
            array.set(index: Int32(index), value: Float(value))
        }
        return array
    }
}
