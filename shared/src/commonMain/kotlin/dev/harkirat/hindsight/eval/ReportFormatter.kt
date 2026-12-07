package dev.harkirat.hindsight.eval

import kotlin.math.roundToInt

/** Renders an [EvalReport] as Markdown (what the CLIs print and what the README quotes). */
object ReportFormatter {
    fun markdown(report: EvalReport, title: String): String = buildString {
        appendLine("# $title")
        appendLine()
        appendLine("- Dataset: `${report.datasetName}` (${report.noteCount} notes, ${report.questionCount} questions)")
        appendLine("- Embedder: `${report.embedderId}`")
        appendLine("- Answer model: `${report.modelName}`")
        appendLine()
        appendLine("## Retrieval (answerable questions, note level)")
        appendLine()
        appendLine("| Mode | Recall@1 | Recall@3 | Recall@5 | MRR |")
        appendLine("|---|---|---|---|---|")
        report.retrieval.forEach {
            appendLine("| ${it.mode.name.lowercase()} | ${pct(it.recallAt1)} | ${pct(it.recallAt3)} | ${pct(it.recallAt5)} | ${dec(it.mrr)} |")
        }
        val a = report.answers ?: return@buildString
        appendLine()
        appendLine("## Answers (hybrid retrieval)")
        appendLine()
        appendLine("| Metric | Value |")
        appendLine("|---|---|")
        appendLine("| Fact coverage (answerable) | ${pct(a.factCoverage)} |")
        appendLine("| Citation precision | ${pct(a.citationPrecision)} |")
        appendLine("| Citation recall | ${pct(a.citationRecall)} |")
        appendLine("| Grounded sentences | ${pct(a.groundedSentenceRate)} |")
        appendLine("| Answers with an invalid citation | ${pct(a.invalidCitationRate)} |")
        appendLine("| Correct abstention (unanswerable) | ${pct(a.abstentionAccuracy)} |")
        appendLine("| False abstention (answerable) | ${pct(a.falseAbstentionRate)} |")
        appendLine("| Errors | ${a.errorCount} |")
        appendLine("| Latency mean / p95 | ${a.meanLatencyMillis} ms / ${a.p95LatencyMillis} ms |")
        appendLine("| Time to first token (mean) | ${a.meanFirstTokenMillis?.let { "$it ms" } ?: "n/a"} |")
        appendLine()
        appendLine("## Per question")
        appendLine()
        appendLine("| Id | Category | Facts | Cited | Abstained | Answer |")
        appendLine("|---|---|---|---|---|---|")
        report.results.forEach { r ->
            val answer = (r.error ?: r.answerText).replace('\n', ' ').replace("|", "\\|").take(160)
            val cited = r.citedNoteIds.joinToString(", ").ifEmpty { "-" }
            val facts = if (r.question.answerable) pct(r.factCoverage) else "-"
            appendLine("| ${r.question.id} | ${r.question.category} | $facts | $cited | ${if (r.abstained) "yes" else "no"} | $answer |")
        }
    }

    fun pct(value: Double): String = "${(value * 100).roundToInt()}%"

    fun dec(value: Double): String {
        val scaled = (value * 100).roundToInt()
        return "${scaled / 100}.${(scaled % 100).toString().padStart(2, '0')}"
    }
}
