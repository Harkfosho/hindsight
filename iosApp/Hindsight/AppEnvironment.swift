import Foundation
import HindsightApple

/// How the app was launched. UI tests pass launch arguments to get a deterministic, in-memory graph.
struct LaunchConfiguration: Equatable {
    enum ModelChoice: Equatable {
        /// Apple's on-device model.
        case onDevice
        /// The deterministic extractive baseline (UI tests, screenshots).
        case baseline
        /// A model that reports Apple Intelligence as off, to exercise the search-only fallback.
        case unavailable
    }

    var inMemory: Bool = false
    var seedSampleNotes: Bool = false
    var model: ModelChoice = .onDevice

    static let uiTestingFlag = "-ui-testing"
    static let modelUnavailableFlag = "-model-unavailable"
    static let emptyFlag = "-empty"

    static func from(arguments: [String]) -> LaunchConfiguration {
        guard arguments.contains(uiTestingFlag) else { return LaunchConfiguration() }
        return LaunchConfiguration(
            inMemory: true,
            seedSampleNotes: !arguments.contains(emptyFlag),
            model: arguments.contains(modelUnavailableFlag) ? .unavailable : .baseline
        )
    }
}

/// The composition root: builds the shared Kotlin core with Apple's implementations injected.
@MainActor
final class AppEnvironment {
    let core: HindsightCore
    let configuration: LaunchConfiguration

    init(configuration: LaunchConfiguration) {
        self.configuration = configuration
        let store = configuration.inMemory ? AppleStores.shared.inMemory() : AppleStores.shared.persistent(fileName: "hindsight.db")
        let embedder: any EmbeddingProvider = configuration.inMemory ? HashingEmbedder(dimension: 256) : NaturalLanguageEmbedder()
        core = HindsightCore(
            store: store,
            embedder: embedder,
            model: Self.model(for: configuration.model),
            clock: SystemClock.shared,
            ids: UuidGenerator.shared,
            askConfig: AskConfig(sourceLimit: 5, reducedSourceLimit: 2, retrievalMode: .hybrid, rewriteOnAbstain: true)
        )
    }

    /// Loads (and for UI tests seeds) the store. Safe to call more than once.
    func start() async throws {
        try await core.load()
        if configuration.seedSampleNotes, core.notesList.state.value.totalCount == 0 {
            try await core.addSampleNotes()
        }
    }

    private static func model(for choice: LaunchConfiguration.ModelChoice) -> any AnswerModel {
        switch choice {
        case .onDevice:
            return FoundationModelsAnswerModel()
        case .baseline:
            return ExtractiveModel(tokenDelayMillis: 40, minCoverage: 0.5, availability: ModelAvailability.companion.AVAILABLE)
        case .unavailable:
            let off = ModelAvailability(status: .appleIntelligenceNotEnabled, detail: "Turn on Apple Intelligence in Settings to get answers.")
            return ExtractiveModel(tokenDelayMillis: 0, minCoverage: 0.5, availability: off)
        }
    }
}
