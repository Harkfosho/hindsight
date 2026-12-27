import Foundation
import Testing
@testable import Hindsight
import HindsightApple

@MainActor
private func makeCore(
    model: any AnswerModel = ExtractiveModel(tokenDelayMillis: 0, minCoverage: 0.5, availability: ModelAvailability.companion.AVAILABLE),
    store: any NoteStore = AppleStores.shared.inMemory()
) -> HindsightCore {
    HindsightCore(
        store: store,
        embedder: HashingEmbedder(dimension: 256),
        model: model,
        clock: SystemClock.shared,
        ids: UuidGenerator.shared,
        askConfig: AskConfig(sourceLimit: 5, reducedSourceLimit: 2, retrievalMode: .hybrid, rewriteOnAbstain: true, rephraseOnGuardrail: true)
    )
}

@Suite("Launch configuration")
struct LaunchConfigurationTests {
    @Test func liveByDefault() {
        #expect(LaunchConfiguration.from(arguments: ["Hindsight"]) == LaunchConfiguration())
    }

    @Test func uiTestingUsesInMemoryBaseline() {
        let config = LaunchConfiguration.from(arguments: ["Hindsight", "-ui-testing"])
        #expect(config.inMemory)
        #expect(config.seedSampleNotes)
        #expect(config.model == .baseline)
    }

    @Test func uiTestingVariants() {
        let config = LaunchConfiguration.from(arguments: ["-ui-testing", "-model-unavailable", "-empty"])
        #expect(config.model == .unavailable)
        #expect(!config.seedSampleNotes)
    }

    @Test func guardrailVariant() {
        let config = LaunchConfiguration.from(arguments: ["-ui-testing", "-model-guardrail"])
        #expect(config.model == .guardrail)
        #expect(config.seedSampleNotes)
    }
}

@Suite("Answer formatting")
struct AnswerFormatterTests {
    @Test func citationsBecomeNoteLinks() {
        let segments: [AnswerSegment] = [
            AnswerSegmentText(text: "You chose Normal Heights"),
            AnswerSegmentCitation(number: 1, noteId: "sample-move", noteTitle: "Apartment decision"),
            AnswerSegmentText(text: "."),
        ]
        let attributed = AnswerFormatter.attributed(segments)
        #expect(String(attributed.characters) == "You chose Normal Heights [1].")
        let links = attributed.runs.compactMap(\.link)
        #expect(links == [AnswerFormatter.noteURL(id: "sample-move")])
        #expect(AnswerFormatter.plainText(segments) == "You chose Normal Heights.")
    }

    @Test func noteIdRoundTripsThroughURL() {
        let id = "8F2C-41 a/b"
        #expect(AnswerFormatter.noteId(from: AnswerFormatter.noteURL(id: id)) == id)
        #expect(AnswerFormatter.noteId(from: URL(string: "https://example.com/note/x")!) == nil)
    }
}

@Suite("Persistence")
@MainActor
struct PersistenceTests {
    @Test func notesSavedBeforeARestartAreLoadedAfterIt() async throws {
        // A throwaway database with a unique name, so the app's own hindsight.db is not touched.
        // The driver accepts only a bare file name and keeps it in Application Support/databases.
        let fileName = "persistence-\(UUID().uuidString).db"
        let databases = try #require(
            FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
        ).appendingPathComponent("databases").path
        defer {
            for suffix in ["", "-wal", "-shm", "-journal"] {
                try? FileManager.default.removeItem(atPath: databases + "/" + fileName + suffix)
            }
        }

        let first = makeCore(store: AppleStores.shared.persistent(fileName: fileName))
        try await first.load()
        let saved = try await first.library.save(id: nil, title: "Persisted title", body: "Persisted body about the move.")
        first.close()

        let second = makeCore(store: AppleStores.shared.persistent(fileName: fileName))
        defer { second.close() }
        try await second.load()
        let loaded = try #require(second.note(id: saved.id))
        #expect(loaded.title == "Persisted title")
        #expect(loaded.body == "Persisted body about the move.")
    }
}

@Suite("Screen models")
@MainActor
struct ScreenModelTests {
    @Test func editorSavesNewNoteAndBecomesClean() async throws {
        let core = makeCore()
        defer { core.close() }
        try await core.load()
        let editor = NoteEditorModel(core: core, noteId: nil)
        #expect(!editor.canSave)
        editor.title = "Coffee"
        editor.body = "18 g in, 36 g out."
        #expect(editor.canSave)

        let id = try #require(await editor.save())
        #expect(core.note(id: id)?.title == "Coffee")
        #expect(!editor.isNew)
        #expect(!editor.canSave, "a freshly saved draft is not dirty")
    }

    @Test func askModelStreamsAnAnswerWithCitations() async throws {
        let core = makeCore()
        defer { core.close() }
        try await core.addSampleNotes()
        let ask = AskModel(core: core)
        let observing = Task { await ask.observe() }
        defer { observing.cancel() }

        ask.ask("What did I decide about the apartment?")
        try await waitUntil { ask.state.phase == .answered }
        #expect(ask.state.citedSources.contains { $0.noteId == "sample-move" })
        #expect(ask.canSubmit, "the question stays in the field and can be asked again")
    }

    @Test func askModelFallsBackToSearchWhenModelIsOff() async throws {
        let off = ExtractiveModel(
            tokenDelayMillis: 0, minCoverage: 0.5,
            availability: ModelAvailability(status: .appleIntelligenceNotEnabled, detail: "Off")
        )
        let core = makeCore(model: off)
        defer { core.close() }
        try await core.addSampleNotes()
        let ask = AskModel(core: core)
        #expect(!ask.availability.isAvailable)
        let observing = Task { await ask.observe() }
        defer { observing.cancel() }

        ask.ask("When is my half marathon?")
        try await waitUntil { ask.state.phase == .searchOnly }
        #expect(ask.state.sources.first?.noteId == "sample-run")
    }

    @Test func emptyQuestionCannotBeSubmitted() {
        let core = makeCore()
        defer { core.close() }
        let ask = AskModel(core: core)
        ask.question = "   "
        #expect(!ask.canSubmit)
    }

    private func waitUntil(timeout: Duration = .seconds(10), _ condition: () -> Bool) async throws {
        let clock = ContinuousClock()
        let deadline = clock.now + timeout
        while !condition() {
            if clock.now > deadline { throw TimeoutError() }
            try await Task.sleep(for: .milliseconds(20))
        }
    }

    struct TimeoutError: Error {}
}
