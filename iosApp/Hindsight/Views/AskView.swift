import HindsightApple
import SwiftUI

struct AskView: View {
    @Bindable var model: AskModel
    let core: HindsightCore
    @State private var path: [NoteRoute] = []
    @FocusState private var fieldFocused: Bool

    var body: some View {
        NavigationStack(path: $path) {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    if !model.availability.isAvailable {
                        UnavailableBanner(availability: model.availability)
                    }
                    content
                }
                .padding()
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .scrollDismissesKeyboard(.interactively)
            .safeAreaInset(edge: .bottom) { questionBar }
            .navigationTitle("Ask")
            .navigationDestination(for: NoteRoute.self) { route in
                NoteEditorView(core: core, route: route)
            }
            .environment(\.openURL, OpenURLAction { url in
                guard let id = AnswerFormatter.noteId(from: url) else { return .systemAction }
                path.append(.existing(id))
                return .handled
            })
        }
        .task { await model.observe() }
        .onAppear { model.refreshAvailability() }
    }

    @ViewBuilder
    private var content: some View {
        let state = model.state
        switch state.phase {
        case .idle:
            Suggestions { model.ask($0) }
        case .searching:
            ProgressRow(text: "Searching your notes…")
        case .answering, .answered:
            AnswerCard(state: state)
            if state.phase == .answered, !state.citedSources.isEmpty {
                SourceList(title: "Sources", sources: state.citedSources, path: $path)
            }
        case .searchOnly:
            Text("Matching notes")
                .font(.headline)
                .accessibilityAddTraits(.isHeader)
            SourceList(title: nil, sources: state.sources, path: $path)
        case .failed:
            Label(
                state.errorMessage ?? "Something went wrong.",
                systemImage: state.errorKind == .guardrailViolation ? "hand.raised" : "exclamationmark.triangle"
            )
                .foregroundStyle(.secondary)
                .accessibilityIdentifier("ask.error")
            if !state.sources.isEmpty {
                SourceList(title: "Matching notes", sources: state.sources, path: $path)
            }
        }
    }

    private var questionBar: some View {
        HStack(alignment: .bottom, spacing: 10) {
            TextField("Ask about your notes", text: $model.question, axis: .vertical)
                .lineLimit(1...4)
                .textFieldStyle(.plain)
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .background(.background.secondary, in: .rect(cornerRadius: 20))
                .focused($fieldFocused)
                .submitLabel(.search)
                .onSubmit(submit)
                .accessibilityIdentifier("ask.field")
            if model.state.isBusy {
                Button("Stop", systemImage: "stop.circle.fill") { model.cancel() }
                    .labelStyle(.iconOnly)
                    .font(.title)
                    .accessibilityIdentifier("ask.stop")
            } else {
                Button("Ask", systemImage: "arrow.up.circle.fill", action: submit)
                    .labelStyle(.iconOnly)
                    .font(.title)
                    .disabled(!model.canSubmit)
                    .accessibilityIdentifier("ask.submit")
            }
        }
        .padding(.horizontal)
        .padding(.vertical, 8)
        .background(.bar)
    }

    private func submit() {
        fieldFocused = false
        model.submit()
    }
}

private struct UnavailableBanner: View {
    let availability: ModelAvailability

    var body: some View {
        Label {
            VStack(alignment: .leading, spacing: 4) {
                Text("Answers are off").font(.headline)
                Text(availability.detail + " You can still search your notes.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
        } icon: {
            Image(systemName: "apple.intelligence")
                .foregroundStyle(.tint)
        }
        .padding()
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(.background.secondary, in: .rect(cornerRadius: 16))
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("ask.unavailable")
    }
}

private struct Suggestions: View {
    let onPick: (String) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Ask a question about your notes. Answers are generated on this device and link to the notes they came from.")
                .foregroundStyle(.secondary)
            ForEach(AskModel.suggestions, id: \.self) { suggestion in
                Button {
                    onPick(suggestion)
                } label: {
                    Label(suggestion, systemImage: "text.bubble")
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                .buttonStyle(.bordered)
            }
        }
    }
}

private struct ProgressRow: View {
    let text: String

    var body: some View {
        HStack(spacing: 10) {
            ProgressView()
            Text(text).foregroundStyle(.secondary)
        }
        .accessibilityElement(children: .combine)
    }
}

private struct AnswerCard: View {
    let state: AskState

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(state.question)
                .font(.headline)
                .accessibilityAddTraits(.isHeader)
            Text(AnswerFormatter.attributed(state.segments))
                .font(.body)
                .textSelection(.enabled)
                .accessibilityIdentifier("ask.answer")
            if state.phase == .answering {
                ProgressRow(text: "Writing…")
            } else if state.abstained {
                Text("Nothing in your notes answered this, so no source is cited.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
        }
        .padding()
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(.background.secondary, in: .rect(cornerRadius: 16))
    }
}

private struct SourceList: View {
    let title: String?
    let sources: [Source]
    @Binding var path: [NoteRoute]

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            if let title {
                Text(title)
                    .font(.headline)
                    .accessibilityAddTraits(.isHeader)
            }
            ForEach(sources, id: \.chunkId) { source in
                Button {
                    path.append(.existing(source.noteId))
                } label: {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("[\(source.number)] \(source.noteTitle)")
                            .font(.subheadline.weight(.semibold))
                        Text(source.text)
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                            .lineLimit(3)
                            .multilineTextAlignment(.leading)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(12)
                    .background(.background.secondary, in: .rect(cornerRadius: 12))
                }
                .buttonStyle(.plain)
                .accessibilityHint("Opens the note")
                .accessibilityIdentifier("ask.source.\(source.noteId)")
            }
        }
    }
}
