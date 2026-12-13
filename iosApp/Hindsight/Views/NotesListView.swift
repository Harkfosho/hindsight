import HindsightApple
import SwiftUI

/// Where a navigation stack can go: an existing note, or a new one.
enum NoteRoute: Hashable {
    case existing(String)
    case new
}

struct NotesListView: View {
    @Bindable var model: NotesListModel
    let core: HindsightCore
    /// Offer demo notes on the empty screen. Only UI-testing launches set this; release builds hide it.
    var offersSampleNotes: Bool = false
    @State private var path: [NoteRoute] = []
    @State private var query = ""

    var body: some View {
        NavigationStack(path: $path) {
            content
                .navigationTitle("Notes")
                .searchable(text: $query, prompt: "Filter notes")
                .onChange(of: query) { _, newValue in model.setQuery(newValue) }
                .toolbar {
                    ToolbarItem(placement: .primaryAction) {
                        Button("New Note", systemImage: "square.and.pencil") { path.append(.new) }
                            .accessibilityIdentifier("notes.new")
                    }
                }
                .navigationDestination(for: NoteRoute.self) { route in
                    NoteEditorView(core: core, route: route)
                }
                .alert("Something went wrong", isPresented: .constant(model.errorMessage != nil)) {
                    Button("OK") { model.errorMessage = nil }
                } message: {
                    Text(model.errorMessage ?? "")
                }
        }
        .task { await model.observe() }
    }

    @ViewBuilder
    private var content: some View {
        let state = model.state
        if state.isEmpty {
            ContentUnavailableView {
                Label("No Notes Yet", systemImage: "note.text")
            } description: {
                Text("Write notes or journal entries, then ask questions about them on the Ask tab. Everything stays on this device.")
            } actions: {
                Button("New Note") { path.append(.new) }
                    .buttonStyle(.borderedProminent)
                if offersSampleNotes {
                    Button("Add Sample Notes") { Task { await model.addSampleNotes() } }
                        .accessibilityIdentifier("notes.addSamples")
                }
            }
        } else if state.hasNoMatches {
            ContentUnavailableView.search(text: state.query)
        } else {
            List {
                ForEach(state.rows, id: \.id) { row in
                    NavigationLink(value: NoteRoute.existing(row.id)) {
                        NoteRowView(row: row)
                    }
                    .swipeActions {
                        Button("Delete", systemImage: "trash", role: .destructive) { model.delete(row.id) }
                    }
                }
            }
            .listStyle(.insetGrouped)
            .accessibilityIdentifier("notes.list")
        }
    }
}

struct NoteRowView: View {
    let row: NoteRow

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(row.title)
                .font(.headline)
            if !row.preview.isEmpty {
                Text(row.preview)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .lineLimit(2)
            }
            Text(Date(timeIntervalSince1970: TimeInterval(row.updatedAt) / 1000), format: .dateTime.month().day().year())
                .font(.caption)
                .foregroundStyle(.tertiary)
        }
        .padding(.vertical, 2)
        .accessibilityElement(children: .combine)
    }
}
