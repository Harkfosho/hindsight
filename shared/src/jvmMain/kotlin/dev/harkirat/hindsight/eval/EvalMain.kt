package dev.harkirat.hindsight.eval

import dev.harkirat.hindsight.model.ExtractiveModel
import dev.harkirat.hindsight.retrieval.HashingEmbedder
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.system.exitProcess

/**
 * CI evaluation: the hashing embedder and the extractive baseline model, both deterministic.
 * Usage: EvalMain <dataset.json> [output.md]
 */
fun main(args: Array<String>) {
    if (args.isEmpty()) {
        System.err.println("Usage: EvalMain <dataset.json> [output.md]")
        exitProcess(2)
    }
    val dataset = EvalDataset.parse(File(args[0]).readText())
    val report = runBlocking {
        EvalRunner(dataset, HashingEmbedder(), ExtractiveModel()).run { index, total, id ->
            System.err.println("[$index/$total] $id")
        }
    }
    val markdown = ReportFormatter.markdown(report, "Hindsight eval: CI fakes (hashing embedder + extractive baseline)")
    println(markdown)
    args.getOrNull(1)?.let { path ->
        File(path).apply { parentFile?.mkdirs() }.writeText(markdown)
        System.err.println("Wrote $path")
    }
}
