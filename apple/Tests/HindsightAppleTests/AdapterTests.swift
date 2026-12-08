import Foundation
import FoundationModels
import Testing
@testable import HindsightApple
import Shared

/// A Swift fake of the Kotlin `AgentTool` protocol that records what it was called with.
final class RecordingTool: NSObject, AgentTool, @unchecked Sendable {
    let name: String = "searchNotes"
    let summary: String = "Searches notes."
    let parameters: [ToolParameter] = [
        ToolParameter(name: "query", summary: "Keywords.", type: .string),
        ToolParameter(name: "source", summary: "A source number.", type: .integer),
    ]
    private(set) var received: [[String: String]] = []

    func invoke(arguments: [String: String]) -> String {
        received.append(arguments)
        return "[1] Result"
    }
}

@Suite("Foundation Models adapter")
struct FoundationModelsAdapterTests {
    @Test("Maps every availability case to the shared status", arguments: [
        (SystemLanguageModel.Availability.available, AvailabilityStatus.available),
        (.unavailable(.deviceNotEligible), .deviceNotEligible),
        (.unavailable(.appleIntelligenceNotEnabled), .appleIntelligenceNotEnabled),
        (.unavailable(.modelNotReady), .modelNotReady),
    ])
    func availability(input: SystemLanguageModel.Availability, expected: AvailabilityStatus) {
        let mapped = FoundationModelsAnswerModel.map(input)
        #expect(mapped.status == expected)
        #expect(mapped.isAvailable == (expected == .available))
    }

    #if os(macOS)
    @Test func mapsLegacyGenerationErrors() {
        let context = LanguageModelSession.GenerationError.Context(debugDescription: "test")
        #expect(FoundationModelsAnswerModel.map(LanguageModelSession.GenerationError.exceededContextWindowSize(context)).kind == .contextWindowExceeded)
        #expect(FoundationModelsAnswerModel.map(LanguageModelSession.GenerationError.guardrailViolation(context)).kind == .guardrailViolation)
        #expect(FoundationModelsAnswerModel.map(LanguageModelSession.GenerationError.unsupportedLanguageOrLocale(context)).kind == .unsupportedLanguage)
        #expect(FoundationModelsAnswerModel.map(CocoaError(.fileNoSuchFile)).kind == .other)
    }
    #endif

    @Test func wrapsKotlinToolsWithTheirSchemaAndDecodesArguments() async throws {
        let kotlinTool = RecordingTool()
        let tool = try KotlinTool(kotlinTool)
        #expect(tool.name == "searchNotes")
        #expect(tool.description == "Searches notes.")

        let output = try await tool.call(arguments: GeneratedContent(properties: ["query": "move", "source": 2]))
        #expect(output == "[1] Result")
        #expect(kotlinTool.received == [["query": "move", "source": "2"]])
    }

    /// The agent's real tools must convert: a failed conversion would leave the model without them.
    @Test func agentToolsConvertToFoundationModelsTools() throws {
        let core = HindsightCore(
            store: AppleStores.shared.inMemory(),
            embedder: NoEmbeddings.shared,
            model: ExtractiveModel(tokenDelayMillis: 0, minCoverage: 0.5, availability: ModelAvailability.companion.AVAILABLE),
            clock: SystemClock.shared,
            ids: UuidGenerator.shared,
            askConfig: AskConfig(sourceLimit: 5, reducedSourceLimit: 2, retrievalMode: .hybrid, rewriteOnAbstain: true, rephraseOnGuardrail: true)
        )
        defer { core.close() }
        let tracker = CitationTracker()
        let search = try KotlinTool(SearchNotesTool(library: core.library, tracker: tracker, limit: 3))
        let read = try KotlinTool(ReadNoteTool(library: core.library, tracker: tracker, maxChars: 1_200))
        #expect(search.name == "searchNotes")
        #expect(read.name == "readNote")
    }

    @Test func missingArgumentsAreLeftOut() {
        let decoded = KotlinTool.decode(GeneratedContent(properties: ["query": "garden"]), specs: [("query", false), ("source", true)])
        #expect(decoded == ["query": "garden"])
    }
}

@Suite("NaturalLanguage embedder")
struct EmbedderTests {
    @Test func convertsVectorsToKotlinArrays() {
        let array = NaturalLanguageEmbedder.kotlinArray([0.5, -1, 2])
        #expect(array.size == 3)
        #expect(array.get(index: 1) == -1)
    }

    @Test func similarSentencesAreCloserThanUnrelatedOnes() throws {
        let embedder = NaturalLanguageEmbedder()
        try #require(embedder.isAvailable, "NLEmbedding sentence model missing on this machine")
        #expect(embedder.modelId.hasPrefix("nl-sentence-en"))
        let move = try #require(embedder.embed(text: "We decided to rent the smaller apartment."))
        let housing = try #require(embedder.embed(text: "Which flat did we choose to lease?"))
        let recipe = try #require(embedder.embed(text: "Simmer the lentils with turmeric and garlic."))
        #expect(Vectors.shared.cosine(a: move, b: housing) > Vectors.shared.cosine(a: move, b: recipe))
    }
}

@Suite("Kotlin to Swift bridge")
struct BridgeTests {
    /// Drives the shared core from Swift exactly as the app does: suspend functions as async calls,
    /// StateFlow as an AsyncSequence (both via SKIE), with a real NLEmbedding and the baseline model.
    @Test(.timeLimit(.minutes(1)))
    func askStreamsStateIntoSwift() async throws {
        let core = HindsightCore(
            store: AppleStores.shared.inMemory(),
            embedder: NaturalLanguageEmbedder(),
            model: ExtractiveModel(tokenDelayMillis: 0, minCoverage: 0.5, availability: ModelAvailability.companion.AVAILABLE),
            clock: SystemClock.shared,
            ids: UuidGenerator.shared,
            askConfig: AskConfig(sourceLimit: 5, reducedSourceLimit: 2, retrievalMode: .hybrid, rewriteOnAbstain: true, rephraseOnGuardrail: true)
        )
        defer { core.close() }
        try await core.addSampleNotes()

        core.ask.submit(question: "What did I decide about the apartment?")
        var phases: [AskPhase] = []
        for await state in core.ask.state {
            if phases.last != state.phase { phases.append(state.phase) }
            if state.phase == .answered {
                #expect(state.citedSources.contains { $0.noteId == "sample-move" })
                break
            }
        }
        #expect(phases.contains(.answering))
    }

    @Test func savedNotesAppearInTheListFlow() async throws {
        let core = HindsightCore(
            store: AppleStores.shared.inMemory(),
            embedder: NoEmbeddings.shared,
            model: ExtractiveModel(tokenDelayMillis: 0, minCoverage: 0.5, availability: ModelAvailability.companion.AVAILABLE),
            clock: SystemClock.shared,
            ids: UuidGenerator.shared,
            askConfig: AskConfig(sourceLimit: 5, reducedSourceLimit: 2, retrievalMode: .hybrid, rewriteOnAbstain: true, rephraseOnGuardrail: true)
        )
        defer { core.close() }
        try await core.load()
        let id = try await core.save(draft: core.draft(noteId: nil).withTitle(value: "Coffee").withBody(value: "18 g in, 36 g out"))
        for await state in core.notesList.state where state.totalCount == 1 {
            #expect(state.rows.first?.id == id)
            #expect(state.rows.first?.title == "Coffee")
            break
        }
    }
}
