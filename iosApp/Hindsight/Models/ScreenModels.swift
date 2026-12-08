import Foundation
import HindsightApple
import Observation
import os

private let log = Logger(subsystem: "dev.harkirat.Hindsight", category: "ui")

/// Mirrors the shared `NotesListController` into SwiftUI.
@MainActor
@Observable
final class NotesListModel {
    private(set) var state: NotesListState
    var errorMessage: String?
    private let core: HindsightCore

    init(core: HindsightCore) {
        self.core = core
        state = core.notesList.state.value
    }

    /// Runs for the lifetime of the view (cancelled by `.task`).
    func observe() async {
        for await next in core.notesList.state {
            state = next
        }
    }

    func setQuery(_ query: String) {
        core.notesList.setQuery(value: query)
    }

    func delete(_ id: String) {
        core.notesList.delete(id: id)
    }

    func addSampleNotes() async {
        do {
            try await core.addSampleNotes()
        } catch {
            log.error("Adding sample notes failed: \(error.localizedDescription, privacy: .public)")
            errorMessage = "Couldn't add the sample notes."
        }
    }
}

/// Holds one note's draft while it is edited.
@MainActor
@Observable
final class NoteEditorModel {
    private(set) var draft: NoteDraft
    private(set) var isSaving = false
    var errorMessage: String?
    private let core: HindsightCore

    init(core: HindsightCore, noteId: String?) {
        self.core = core
        draft = core.draft(noteId: noteId)
    }

    var title: String {
        get { draft.title }
        set { draft = draft.withTitle(value: newValue) }
    }

    var body: String {
        get { draft.body }
        set { draft = draft.withBody(value: newValue) }
    }

    var canSave: Bool { draft.canSave && !isSaving }
    var isNew: Bool { draft.isNew }

    /// Saves and returns the note id, or nil after surfacing an error.
    func save() async -> String? {
        guard canSave else { return nil }
        isSaving = true
        defer { isSaving = false }
        do {
            let id = try await core.save(draft: draft)
            draft = core.draft(noteId: id)
            return id
        } catch {
            log.error("Saving a note failed: \(error.localizedDescription, privacy: .public)")
            errorMessage = "Couldn't save this note. Try again."
            return nil
        }
    }

    func delete() async -> Bool {
        guard let id = draft.noteId else { return true }
        do {
            try await core.delete(noteId: id)
            return true
        } catch {
            log.error("Deleting a note failed: \(error.localizedDescription, privacy: .public)")
            errorMessage = "Couldn't delete this note."
            return false
        }
    }
}

/// Mirrors the shared `AskController` into SwiftUI.
@MainActor
@Observable
final class AskModel {
    private(set) var state: AskState
    private(set) var availability: ModelAvailability
    var question: String = ""
    private let core: HindsightCore

    init(core: HindsightCore) {
        self.core = core
        state = core.ask.state.value
        availability = core.ask.modelAvailability()
    }

    func observe() async {
        for await next in core.ask.state {
            state = next
        }
    }

    /// Re-checked when the screen appears: Apple Intelligence can be switched on while the app runs.
    func refreshAvailability() {
        availability = core.ask.modelAvailability()
    }

    var canSubmit: Bool { !question.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && !state.isBusy }

    func submit() {
        guard canSubmit else { return }
        core.ask.submit(question: question)
    }

    func ask(_ suggestion: String) {
        question = suggestion
        submit()
    }

    func cancel() {
        core.ask.cancel()
    }

    func note(id: String) -> Note? {
        core.note(id: id)
    }

    static let suggestions: [String] = [
        "What did I decide about the move?",
        "What did the physio say about my knee?",
        "When is my half marathon?",
    ]
}
