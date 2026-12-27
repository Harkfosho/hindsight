package dev.harkirat.hindsight.android.report

import androidx.annotation.StringRes
import dev.harkirat.hindsight.agent.AnswerSegment
import dev.harkirat.hindsight.android.R

/** Why someone reports an answer. [emailLabel] is what the developer reads, so it is not translated. */
enum class ReportReason(@StringRes val label: Int, val emailLabel: String) {
    OFFENSIVE(R.string.report_reason_offensive, "Offensive or harmful"),
    INACCURATE(R.string.report_reason_inaccurate, "Wrong or not in my notes"),
    OTHER(R.string.report_reason_other, "Something else"),
}

/** The question and answer being reported. They can quote private notes, so sharing them is opt-in. */
data class ReportedContent(val question: String, val answer: String)

data class AnswerReport(
    val reason: ReportReason,
    val comment: String,
    /** Null unless the user chose to include the question and answer. */
    val content: ReportedContent?,
    val appVersion: String,
    val androidVersion: String,
) {
    val subject: String get() = "Hindsight answer report: ${reason.emailLabel}"

    val body: String
        get() = buildString {
            append("Reason: ").append(reason.emailLabel).append('\n')
            if (comment.isNotBlank()) append("Comment: ").append(comment.trim()).append('\n')
            if (content != null) {
                append("\nQuestion: ").append(content.question).append('\n')
                append("Answer: ").append(content.answer).append('\n')
            }
            append("\nHindsight ").append(appVersion).append(", Android ").append(androidVersion).append('\n')
        }

    companion object {
        /** Keeps the report well under Android's limit on what one app can hand to another. */
        const val MAX_COMMENT_CHARS: Int = 1_000
    }
}

/** The answer as shown on screen, with "[n]" for each citation. */
fun plainText(segments: List<AnswerSegment>): String = segments.joinToString("") { segment ->
    when (segment) {
        is AnswerSegment.Text -> segment.text
        is AnswerSegment.Citation -> "[${segment.number}]"
    }
}
