import Foundation
import HindsightApple
import Shared

// Runs the shared evaluation suite on macOS with Apple's on-device models (or the fakes, for comparison).
//
// Usage: hindsight-eval [--dataset PATH] [--embedder nl|hashing] [--model apple|extractive|none] [--judge apple|none] [--out PATH]

struct Options {
    var dataset = "../eval/dataset.json"
    var embedder = "nl"
    var model = "apple"
    /// Entailment-style grounding judge. Defaults to Apple's model when answers come from it.
    var judge: String?
    var out: String?

    static func parse(_ arguments: [String]) throws -> Options {
        var options = Options()
        var iterator = arguments.makeIterator()
        while let flag = iterator.next() {
            guard let value = iterator.next() else { throw UsageError(message: "Missing value for \(flag)") }
            switch flag {
            case "--dataset": options.dataset = value
            case "--embedder": options.embedder = value
            case "--model": options.model = value
            case "--judge": options.judge = value
            case "--out": options.out = value
            default: throw UsageError(message: "Unknown flag \(flag)")
            }
        }
        return options
    }
}

struct UsageError: Error, CustomStringConvertible {
    let message: String
    var description: String { message + "\nUsage: hindsight-eval [--dataset PATH] [--embedder nl|hashing] [--model apple|extractive|none] [--judge apple|none] [--out PATH]" }
}

final class StderrProgress: NSObject, EvalProgress {
    func onQuestion(index: Int32, total: Int32, questionId: String) {
        FileHandle.standardError.write(Data("[\(index)/\(total)] \(questionId)\n".utf8))
    }
}

func makeEmbedder(_ name: String) throws -> any EmbeddingProvider {
    switch name {
    case "nl":
        let embedder = NaturalLanguageEmbedder()
        guard embedder.isAvailable else { throw UsageError(message: "NLEmbedding sentence embedding is not available on this Mac.") }
        return embedder
    case "hashing": return HashingEmbedder(dimension: 256)
    default: throw UsageError(message: "Unknown embedder \(name)")
    }
}

func makeModel(_ name: String) throws -> (any AnswerModel)? {
    switch name {
    case "apple":
        let model = FoundationModelsAnswerModel()
        let availability = model.availability()
        guard availability.isAvailable else {
            throw UsageError(message: "The on-device model is unavailable: \(availability.status) \(availability.detail)")
        }
        return model
    case "extractive": return ExtractiveModel(tokenDelayMillis: 0, minCoverage: 0.5, availability: ModelAvailability.companion.AVAILABLE)
    case "none": return nil
    default: throw UsageError(message: "Unknown model \(name)")
    }
}

func makeJudge(_ name: String) throws -> (any SupportJudge)? {
    switch name {
    case "apple":
        guard let model = try makeModel("apple") else { throw UsageError(message: "The judge needs Apple's on-device model") }
        return ModelSupportJudge(model: model)
    case "none": return nil
    default: throw UsageError(message: "Unknown judge \(name)")
    }
}

do {
    let options = try Options.parse(Array(CommandLine.arguments.dropFirst()))
    let text = try String(contentsOfFile: options.dataset, encoding: .utf8)
    let dataset = EvalDataset.companion.parse(text: text)
    let judge = try makeJudge(options.judge ?? (options.model == "apple" ? "apple" : "none"))
    let runner = EvalRunner(dataset: dataset, embedder: try makeEmbedder(options.embedder), model: try makeModel(options.model), judge: judge)
    let report = try await runner.run(progress: StderrProgress())
    let title = "Hindsight eval: \(options.embedder) embedder + \(options.model) model (macOS \(ProcessInfo.processInfo.operatingSystemVersionString))"
    let markdown = ReportFormatter.shared.markdown(report: report, title: title)
    print(markdown)
    if let out = options.out {
        try markdown.write(toFile: out, atomically: true, encoding: .utf8)
        FileHandle.standardError.write(Data("Wrote \(out)\n".utf8))
    }
} catch {
    FileHandle.standardError.write(Data("error: \(error)\n".utf8))
    exit(1)
}
