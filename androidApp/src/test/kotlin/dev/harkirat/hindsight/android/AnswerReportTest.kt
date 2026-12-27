package dev.harkirat.hindsight.android

import dev.harkirat.hindsight.agent.AnswerSegment
import dev.harkirat.hindsight.android.report.AnswerReport
import dev.harkirat.hindsight.android.report.ReportReason
import dev.harkirat.hindsight.android.report.ReportedContent
import dev.harkirat.hindsight.android.report.plainText
import org.junit.Assert.assertEquals
import org.junit.Test

class AnswerReportTest {
    private val report = AnswerReport(
        reason = ReportReason.OFFENSIVE,
        comment = "",
        content = null,
        appVersion = "1.0.0 (4)",
        androidVersion = "16",
    )

    @Test
    fun aMinimalReportHoldsOnlyTheReasonAndVersions() {
        assertEquals("Hindsight answer report: Offensive or harmful", report.subject)
        assertEquals("Reason: Offensive or harmful\n\nHindsight 1.0.0 (4), Android 16\n", report.body)
    }

    @Test
    fun theCommentQuestionAndAnswerAreAddedWhenGiven() {
        val full = report.copy(
            comment = "  Rude.  ",
            content = ReportedContent("When is my race?", "In May. [1]"),
        )
        assertEquals(
            "Reason: Offensive or harmful\nComment: Rude.\n\nQuestion: When is my race?\nAnswer: In May. [1]\n\n" +
                "Hindsight 1.0.0 (4), Android 16\n",
            full.body,
        )
    }

    @Test
    fun plainTextKeepsCitationNumbers() {
        val segments = listOf(
            AnswerSegment.Text("In May. "),
            AnswerSegment.Citation(1, "note-1", "Training"),
        )
        assertEquals("In May. [1]", plainText(segments))
    }
}
