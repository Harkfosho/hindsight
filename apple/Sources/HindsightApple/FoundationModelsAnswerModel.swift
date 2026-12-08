import Foundation
import FoundationModels
import os
import Shared

/// The shared core's `AnswerModel`, implemented with Apple's on-device Foundation Models.
///
/// Each Kotlin `AgentTool` becomes a native `Tool`, so the framework runs its own tool-calling loop
/// while every tool executes in Kotlin (which is how the shared `CitationTracker` sees every passage).
public final class FoundationModelsAnswerModel: NSObject, AnswerModel, @unchecked Sendable {
    private let model: SystemLanguageModel
    private let temperature: Double

    public init(model: SystemLanguageModel = .default, temperature: Double = 0.2) {
        self.model = model
        self.temperature = temperature
    }

    public var modelName: String { "apple-foundation-models-on-device" }

    public func availability() -> ModelAvailability {
        Self.map(model.availability)
    }

    public func openSession(instructions: String, tools: [any AgentTool]) -> any AnswerSession {
        FoundationModelsSession(model: model, instructions: instructions, tools: tools, temperature: temperature)
    }

    static func map(_ availability: SystemLanguageModel.Availability) -> ModelAvailability {
        switch availability {
        case .available:
            return ModelAvailability(status: .available, detail: "")
        case .unavailable(.deviceNotEligible):
            return ModelAvailability(status: .deviceNotEligible, detail: "This device doesn't support Apple Intelligence.")
        case .unavailable(.appleIntelligenceNotEnabled):
            return ModelAvailability(status: .appleIntelligenceNotEnabled, detail: "Turn on Apple Intelligence in Settings to get answers.")
        case .unavailable(.modelNotReady):
            return ModelAvailability(status: .modelNotReady, detail: "The on-device model is still downloading.")
        case .unavailable:
            return ModelAvailability(status: .unavailable, detail: "The on-device model is unavailable.")
        }
    }

    static func map(_ error: any Error) -> ModelError {
        if #available(iOS 27.0, macOS 27.0, *), let error = error as? LanguageModelError {
            return map(error)
        }
        #if os(macOS)
        // macOS 26 still throws the older error type (deprecated from macOS 27, so no warning here).
        if let error = error as? LanguageModelSession.GenerationError {
            return mapLegacy(error)
        }
        #endif
        return ModelError(kind: .other, message: error.localizedDescription)
    }

    @available(iOS 27.0, macOS 27.0, *)
    static func map(_ error: LanguageModelError) -> ModelError {
        switch error {
        case .contextSizeExceeded:
            return ModelError(kind: .contextWindowExceeded, message: Message.contextWindow)
        case .guardrailViolation, .refusal:
            return ModelError(kind: .guardrailViolation, message: Message.guardrail)
        case .unsupportedLanguageOrLocale:
            return ModelError(kind: .unsupportedLanguage, message: Message.language)
        case .rateLimited:
            return ModelError(kind: .rateLimited, message: Message.busy)
        default:
            return ModelError(kind: .other, message: error.localizedDescription)
        }
    }

    #if os(macOS)
    static func mapLegacy(_ error: LanguageModelSession.GenerationError) -> ModelError {
        switch error {
        case .exceededContextWindowSize:
            return ModelError(kind: .contextWindowExceeded, message: Message.contextWindow)
        case .guardrailViolation, .refusal:
            return ModelError(kind: .guardrailViolation, message: Message.guardrail)
        case .unsupportedLanguageOrLocale:
            return ModelError(kind: .unsupportedLanguage, message: Message.language)
        case .rateLimited, .concurrentRequests:
            return ModelError(kind: .rateLimited, message: Message.busy)
        default:
            return ModelError(kind: .other, message: error.localizedDescription)
        }
    }
    #endif

    enum Message {
        static let contextWindow = "The question and notes were too long for the on-device model."
        static let guardrail = "The on-device model declined to answer this question."
        static let language = "The on-device model doesn't support this language yet."
        static let busy = "The on-device model is busy. Try again in a moment."
    }
}

final class FoundationModelsSession: NSObject, AnswerSession, @unchecked Sendable {
    private static let log = Logger(subsystem: "dev.harkirat.Hindsight", category: "model")
    private let model: SystemLanguageModel
    private let instructions: String
    private let tools: [KotlinTool]
    private let options: GenerationOptions

    init(model: SystemLanguageModel, instructions: String, tools: [any AgentTool], temperature: Double) {
        self.model = model
        self.instructions = instructions
        self.tools = tools.compactMap { tool in
            do {
                return try KotlinTool(tool)
            } catch {
                // The model would silently answer without this tool, so make the drop visible.
                Self.log.error("Dropping tool \(tool.name, privacy: .public): \(error.localizedDescription, privacy: .public)")
                return nil
            }
        }
        self.options = GenerationOptions(temperature: temperature)
    }

    func streamResponse(prompt: String, observer: any ResponseObserver) -> any CancellationHandle {
        let session = LanguageModelSession(model: model, tools: tools, instructions: instructions)
        let observer = UncheckedSendable(observer)
        let options = options
        let task = Task.detached(priority: .userInitiated) {
            var latest = ""
            do {
                for try await snapshot in session.streamResponse(to: prompt, options: options) {
                    latest = snapshot.content
                    observer.value.onPartial(text: latest)
                }
                observer.value.onComplete(text: latest)
            } catch is CancellationError {
                // The collector went away; Kotlin has already stopped listening.
            } catch {
                observer.value.onFailure(error: FoundationModelsAnswerModel.map(error))
            }
        }
        return TaskCancellationHandle(task: task)
    }
}

final class TaskCancellationHandle: NSObject, CancellationHandle, @unchecked Sendable {
    private let task: Task<Void, Never>

    init(task: Task<Void, Never>) {
        self.task = task
    }

    func cancel() {
        task.cancel()
    }
}

/// Wraps a Kotlin `AgentTool` as a Foundation Models `Tool` with a dynamic argument schema.
struct KotlinTool: Tool {
    typealias Arguments = GeneratedContent
    typealias Output = String

    let name: String
    let description: String
    let parameters: GenerationSchema
    private let specs: [(name: String, isInteger: Bool)]
    private let tool: UncheckedSendable<any AgentTool>

    init(_ tool: any AgentTool) throws {
        name = tool.name
        description = tool.summary
        specs = tool.parameters.map { ($0.name, $0.type == .integer) }
        let properties = tool.parameters.map { parameter in
            DynamicGenerationSchema.Property(
                name: parameter.name,
                description: parameter.summary,
                schema: parameter.type == .integer
                    ? DynamicGenerationSchema(type: Int.self)
                    : DynamicGenerationSchema(type: String.self)
            )
        }
        parameters = try GenerationSchema(
            root: DynamicGenerationSchema(name: tool.name, description: tool.summary, properties: properties),
            dependencies: []
        )
        self.tool = UncheckedSendable(tool)
    }

    func call(arguments: GeneratedContent) async throws -> String {
        tool.value.invoke(arguments: Self.decode(arguments, specs: specs))
    }

    static func decode(_ content: GeneratedContent, specs: [(name: String, isInteger: Bool)]) -> [String: String] {
        var decoded: [String: String] = [:]
        for spec in specs {
            if spec.isInteger, let value = try? content.value(Int.self, forProperty: spec.name) {
                decoded[spec.name] = String(value)
            } else if let value = try? content.value(String.self, forProperty: spec.name) {
                decoded[spec.name] = value
            }
        }
        return decoded
    }
}
