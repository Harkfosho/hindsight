import HindsightApple
import SwiftUI

struct NoteEditorView: View {
    @State private var model: NoteEditorModel
    @Environment(\.dismiss) private var dismiss
    @State private var confirmingDelete = false
    @FocusState private var focusedField: Field?

    enum Field { case title, body }

    init(core: HindsightCore, route: NoteRoute) {
        switch route {
        case .existing(let id): _model = State(initialValue: NoteEditorModel(core: core, noteId: id))
        case .new: _model = State(initialValue: NoteEditorModel(core: core, noteId: nil))
        }
    }

    var body: some View {
        @Bindable var model = model
        VStack(spacing: 0) {
            TextField("Title", text: $model.title, axis: .vertical)
                .font(.title2.weight(.semibold))
                .focused($focusedField, equals: .title)
                .submitLabel(.next)
                .onSubmit { focusedField = .body }
                .padding(.horizontal)
                .padding(.top, 8)
                .accessibilityIdentifier("editor.title")
            TextEditor(text: $model.body)
                .font(.body)
                .focused($focusedField, equals: .body)
                .scrollContentBackground(.hidden)
                .padding(.horizontal, 11)
                .accessibilityLabel("Note text")
                .accessibilityIdentifier("editor.body")
        }
        .navigationTitle(model.isNew ? "New Note" : "Note")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button("Save") {
                    Task {
                        if await model.save() != nil { dismiss() }
                    }
                }
                .disabled(!model.canSave)
                .accessibilityIdentifier("editor.save")
            }
            if !model.isNew {
                ToolbarItem(placement: .secondaryAction) {
                    Button("Delete Note", systemImage: "trash", role: .destructive) { confirmingDelete = true }
                }
            }
        }
        .confirmationDialog("Delete this note?", isPresented: $confirmingDelete, titleVisibility: .visible) {
            Button("Delete Note", role: .destructive) {
                Task {
                    if await model.delete() { dismiss() }
                }
            }
        }
        .alert("Something went wrong", isPresented: .constant(model.errorMessage != nil)) {
            Button("OK") { model.errorMessage = nil }
        } message: {
            Text(model.errorMessage ?? "")
        }
        .onAppear {
            if model.isNew { focusedField = .title }
        }
    }
}
