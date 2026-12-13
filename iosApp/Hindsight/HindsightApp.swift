import HindsightApple
import os
import SwiftUI

@main
struct HindsightApp: App {
    @State private var environment = AppEnvironment(configuration: .from(arguments: ProcessInfo.processInfo.arguments))

    var body: some Scene {
        WindowGroup {
            RootView(environment: environment)
        }
    }
}

struct RootView: View {
    let environment: AppEnvironment
    @State private var notes: NotesListModel
    @State private var ask: AskModel
    @State private var selectedTab: Tab = .notes
    @State private var startError: String?

    enum Tab: Hashable { case notes, ask }

    init(environment: AppEnvironment) {
        self.environment = environment
        _notes = State(initialValue: NotesListModel(core: environment.core))
        _ask = State(initialValue: AskModel(core: environment.core))
    }

    var body: some View {
        TabView(selection: $selectedTab) {
            SwiftUI.Tab("Notes", systemImage: "note.text", value: Tab.notes) {
                NotesListView(
                    model: notes,
                    core: environment.core,
                    offersSampleNotes: environment.configuration.inMemory
                )
            }
            SwiftUI.Tab("Ask", systemImage: "text.magnifyingglass", value: Tab.ask) {
                AskView(model: ask, core: environment.core)
            }
        }
        .task {
            do {
                try await environment.start()
            } catch {
                Logger(subsystem: "dev.harkirat.Hindsight", category: "startup")
                    .error("Loading notes failed: \(error.localizedDescription, privacy: .public)")
                startError = "Your notes couldn't be loaded."
            }
        }
        .alert("Something went wrong", isPresented: .constant(startError != nil)) {
            Button("OK") { startError = nil }
        } message: {
            Text(startError ?? "")
        }
    }
}
