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
        report.judgeName?.let { appendLine("- Grounding judge: `$it`") }
        appendLine()
        appendLine("## Retrieval (answerable questions, note level)")
        appendLine()
        appendLine("| Mode | Recall@1 | Recall@3 | Recall@5 | MRR |")
        appendLine("|---|---|---|---|---|")
        report.retrieval.forEach {
            appendLine("| ${modeLabel(it)} | ${pct(it.recallAt1)} | ${pct(it.recallAt3)} | ${pct(it.recallAt5)} | ${dec(it.mrr)} |")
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
        appendLine("| Grounded sentences (lexical) | ${pct(a.groundedSentenceRate)} |")
        a.judgedGroundedRate?.let {
            appendLine("| Grounded sentences (judge) | ${pct(it)} (${a.judgeUnclearSentences} unclear) |")
        }
        a.judgeControlRejectRate?.let {
            appendLine("| Judge control: rejects a sentence against an unrelated note | ${pct(it)} (${a.judgeControlCount} pairs) |")
        }
        appendLine("| Answers with an invalid citation | ${pct(a.invalidCitationRate)} |")
        appendLine("| Correct abstention (unanswerable) | ${pct(a.abstentionAccuracy)} |")
        appendLine("| False abstention (answerable) | ${pct(a.falseAbstentionRate)} |")
        appendLine("| Errors | ${a.errorCount} |")
        appendLine("| Latency mean / p95 | ${a.meanLatencyMillis} ms / ${a.p95LatencyMillis} ms |")
        appendLine("| Time to first token (mean) | ${a.meanFirstTokenMillis?.let { "$it ms" } ?: "n/a"} |")
        val disagreements = report.results.flatMap { r ->
            r.sentences.filter { s ->
                s.judged != null && s.judged != Verdict.UNCLEAR && s.check.supported != (s.judged == Verdict.SUPPORTED)
            }.map { r.question.id to it }
        }
        if (report.judgeName != null) {
            appendLine()
            appendLine("## Grounding: lexical check vs judge")
            appendLine()
            if (disagreements.isEmpty()) {
                appendLine("The lexical check and the judge agreed on every sentence.")
            } else {
                appendLine("| Id | Lexical | Judge | Sentence |")
                appendLine("|---|---|---|---|")
                disagreements.forEach { (id, s) ->
                    val lexical = if (s.check.supported) "supported" else "unsupported (${pct(s.check.support)} overlap)"
                    val judged = s.judged?.name?.lowercase().orEmpty()
                    val sentence = cell(s.check.sentence)
                    appendLine("| $id | $lexical | $judged | $sentence |")
                }
            }
        }
        appendLine()
        appendLine("## Per question")
        appendLine()
        appendLine("| Id | Category | Facts | Cited | Sources | Tool calls | Abstained | Answer |")
        appendLine("|---|---|---|---|---|---|---|---|")
        report.results.forEach { r ->
            val answer = cell(displayAnswer(r.error, r.answerText))
            val cited = r.citedNoteIds.joinToString(", ").ifEmpty { "-" }
            val sources = r.sourceNoteIds.joinToString(", ").ifEmpty { "-" }
            val facts = if (r.question.answerable) pct(r.factCoverage) else "-"
            appendLine("| ${r.question.id} | ${r.question.category} | $facts | $cited | $sources | ${r.toolCalls} | ${if (r.abstained) "yes" else "no"} | $answer |")
        }
    }

    /** Table cell text: escape pipes, flatten newlines, truncate with an ellipsis. */
    private fun cell(text: String, limit: Int = 160): String {
        val flat = text.replace('\n', ' ').replace("|", "\\|")
        if (flat.length <= limit) return flat
        return flat.take(limit - 1).trimEnd() + "…"
    }

    /** Prefer a short human label over raw error-kind prefixes in the answer column. */
    private fun displayAnswer(error: String?, answerText: String): String {
        val raw = error ?: answerText
        return when {
            raw.startsWith("GUARDRAIL_VIOLATION:") ->
                "Declined by on-device guardrails. Try rephrasing the question."
            else -> raw
        }
    }

    /** "hybrid" for what the app ships; sweep rows also name their weights, e.g. "hybrid (lexical 1.00, semantic 0.50)". */
    fun modeLabel(scores: RetrievalScores): String {
        val name = scores.mode.name.lowercase()
        val w = scores.weights ?: return name
        val weights = "lexical ${dec(w.lexical)}, semantic ${dec(w.semantic)}"
        return if (scores.isSweep) "$name sweep ($weights)" else "**$name** ($weights, shipped)"
    }

    fun pct(value: Double): String = "${(value * 100).roundToInt()}%"

    fun dec(value: Double): String {
        val scaled = (value * 100).roundToInt()
        return "${scaled / 100}.${(scaled % 100).toString().padStart(2, '0')}"
    }
}
