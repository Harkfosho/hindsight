package dev.harkirat.hindsight

import dev.harkirat.hindsight.agent.AnswerPolicy
import dev.harkirat.hindsight.agent.AnswerSegment
import dev.harkirat.hindsight.agent.AskConfig
import dev.harkirat.hindsight.agent.AskAgent
import dev.harkirat.hindsight.agent.AskEvent
import dev.harkirat.hindsight.agent.CitationParser
import dev.harkirat.hindsight.agent.Prompts
import dev.harkirat.hindsight.agent.Source
import dev.harkirat.hindsight.model.AvailabilityStatus
import dev.harkirat.hindsight.model.ModelAvailability
import dev.harkirat.hindsight.model.ModelError
import dev.harkirat.hindsight.model.ModelErrorKind
import dev.harkirat.hindsight.model.ModelEvent
import dev.harkirat.hindsight.model.responses
import dev.harkirat.hindsight.notes.NoteLibrary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CitationParserTest {
    private val sources = listOf(
        Source(1, "move", "Apartment", "move#0", "We chose Normal Heights.", "2026-09-14"),
        Source(2, "move", "Apartment", "move#1", "Lease starts November 1.", "2026-09-14"),
        Source(3, "run", "Running", "run#0", "Race on December 13.", "2026-08-03"),
    )

    @Test
    fun parsesSingleAndGroupedMarkers() {
        assertEquals(listOf(1, 3, 2), CitationParser.citedNumbers("A [1]. B [3, 2]."))
    }

    @Test
    fun segmentsDropUnknownNumbersAndCollapseSameNote() {
        val segments = CitationParser.segments("You moved [1][2]. Race soon [3][9].", sources)
        assertEquals(
            listOf(
                AnswerSegment.Text("You moved"),
                AnswerSegment.Citation(1, "move", "Apartment"),
                AnswerSegment.Text(". Race soon"),
                AnswerSegment.Citation(3, "run", "Running"),
                AnswerSegment.Text("."),
            ),
            segments,
        )
    }

    @Test
    fun trimsHalfWrittenMarkerWhileStreaming() {
        assertEquals("You chose Normal Heights", CitationParser.trimPartialMarker("You chose Normal Heights [1"))
        assertEquals("Done [1].", CitationParser.trimPartialMarker("Done [1]."))
    }

    @Test
    fun detectsAbstention() {
        assertTrue(AnswerPolicy.isAbstention(AnswerPolicy.NOT_FOUND))
        assertTrue(AnswerPolicy.isAbstention("Sorry, I couldn’t find anything about that."))
        assertTrue(!AnswerPolicy.isAbstention("You chose Normal Heights [1]."))
    }
}

class AskAgentTest {
    private suspend fun library(): NoteLibrary = testLibrary().apply {
        save(null, "Apartment decision", "Decided to take the smaller place in Normal Heights. Rent is 2350.")
        save(null, "Half marathon", "The race is the Bay Trail Half on December 13.")
        save(null, "Dal recipe", "Red lentils, garlic, cumin and lemon.")
    }

    @Test
    fun streamsThenReturnsCheckedCitations() = runTest {
        val model = ScriptedModel(
            listOf(
                listOf(
                    Step.Partial("You chose"),
                    Step.Partial("You chose Normal Heights [1"),
                    Step.Complete("You chose Normal Heights [1]. Also see [7]."),
                ),
            ),
        )
        val events = AskAgent(library(), model).ask("What did I decide about the apartment?").toList()

        assertEquals(AskEvent.Searching, events.first())
        val sources = assertIs<AskEvent.SourcesFound>(events[1]).sources
        assertEquals("Apartment decision", sources.first().noteTitle)
        val partials = events.filterIsInstance<AskEvent.Answering>()
        assertEquals(2, partials.size)
        assertEquals(listOf(AnswerSegment.Text("You chose Normal Heights")), partials.last().segments)

        val answer = assertIs<AskEvent.Answered>(events.last()).answer
        assertEquals(listOf("Apartment decision"), answer.citedSources.map { it.noteTitle })
        assertEquals(listOf(7), answer.invalidCitations)
        assertTrue(!answer.abstained)
        assertTrue(model.prompts.single().contains("[1] Apartment decision"))
        assertTrue(model.prompts.single().endsWith("Question: What did I decide about the apartment?"))
    }

    @Test
    fun toolResultsBecomeCitableSources() = runTest {
        val model = ScriptedModel(
            listOf(
                listOf(
                    Step.CallTool("searchNotes", mapOf("query" to "lentils garlic")),
                    Step.CallTool("readNote", mapOf("source" to "2")),
                    Step.Complete("Use garlic and cumin [2]."),
                ),
            ),
        )
        val events = AskAgent(library(), model, AskConfig(sourceLimit = 1)).ask("When is the race?").toList()

        assertEquals("Half marathon", assertIs<AskEvent.SourcesFound>(events[1]).sources.single().noteTitle)
        assertTrue(model.toolResults[0].startsWith("[2] Dal recipe"), model.toolResults[0])
        assertTrue(model.toolResults[1].startsWith("[2] Dal recipe ("), "readNote returns the full note")
        val answer = assertIs<AskEvent.Answered>(events.last()).answer
        assertEquals(listOf("searchNotes", "readNote"), answer.toolCalls.map { it.tool })
        assertEquals(listOf("Dal recipe"), answer.citedSources.map { it.noteTitle })
        assertTrue(answer.invalidCitations.isEmpty())
    }

    @Test
    fun unavailableModelFallsBackToSearchResults() = runTest {
        val unavailable = ModelAvailability(AvailabilityStatus.APPLE_INTELLIGENCE_NOT_ENABLED, "Turn on Apple Intelligence")
        val model = ScriptedModel(listOf(listOf(Step.Complete("never"))), unavailable)
        val last = AskAgent(library(), model).ask("When is the race?").toList().last()
        val searchOnly = assertIs<AskEvent.SearchOnly>(last)
        assertEquals(AvailabilityStatus.APPLE_INTELLIGENCE_NOT_ENABLED, searchOnly.availability.status)
        assertEquals("Half marathon", searchOnly.sources.first().noteTitle)
        assertTrue(model.prompts.isEmpty())
    }

    @Test
    fun retriesWithFewerSourcesWhenContextOverflows() = runTest {
        val overflow = ModelError(ModelErrorKind.CONTEXT_WINDOW_EXCEEDED, "too long")
        val model = ScriptedModel(listOf(listOf(Step.Fail(overflow)), listOf(Step.Complete("Normal Heights [1]."))))
        val events = AskAgent(library(), model).ask("apartment garlic race lentils").toList()
        assertIs<AskEvent.Answered>(events.last())
        assertEquals(2, model.prompts.size)
        assertTrue(Regex("""^\[\d+]""", RegexOption.MULTILINE).findAll(model.prompts[1]).count() <= 2)
    }

    @Test
    fun otherErrorsFailWithSources() = runTest {
        val model = ScriptedModel(listOf(listOf(Step.Fail(ModelError(ModelErrorKind.OTHER, "broken")))))
        val failed = assertIs<AskEvent.Failed>(AskAgent(library(), model).ask("apartment").toList().last())
        assertEquals(ModelErrorKind.OTHER, failed.error.kind)
        assertTrue(failed.sources.isNotEmpty())
        assertEquals(1, model.prompts.size)
    }

    private val refusal = ModelError(ModelErrorKind.GUARDRAIL_VIOLATION, "blocked")

    @Test
    fun guardrailRefusalRetriesOnceWithNeutralFraming() = runTest {
        val model = ScriptedModel(listOf(listOf(Step.Fail(refusal)), listOf(Step.Complete("The race is on December 13 [1]."))))
        val events = AskAgent(library(), model).ask("When is the race?").toList()

        assertEquals(2, model.prompts.size)
        assertTrue(model.prompts[1].endsWith("Question: Summarize what my notes say about this: When is the race?"), model.prompts[1])
        val answer = assertIs<AskEvent.Answered>(events.last()).answer
        assertEquals(listOf("Half marathon"), answer.citedSources.map { it.noteTitle })
    }

    @Test
    fun secondGuardrailRefusalFailsWithItsKind() = runTest {
        val model = ScriptedModel(listOf(listOf(Step.Fail(refusal))))
        val failed = assertIs<AskEvent.Failed>(AskAgent(library(), model).ask("When is the race?").toList().last())

        assertEquals(2, model.prompts.size, "one rephrased retry, no more")
        assertEquals(ModelErrorKind.GUARDRAIL_VIOLATION, failed.error.kind)
        assertEquals("Half marathon", failed.sources.first().noteTitle)
    }

    @Test
    fun guardrailRephraseCanBeTurnedOff() = runTest {
        val model = ScriptedModel(listOf(listOf(Step.Fail(refusal))))
        val events = AskAgent(library(), model, AskConfig(rephraseOnGuardrail = false)).ask("When is the race?").toList()

        assertEquals(1, model.prompts.size)
        assertIs<AskEvent.Failed>(events.last())
    }

    @Test
    fun abstentionTriggersKeywordRewriteAndASecondAnswer() = runTest {
        val library = library().apply {
            save(null, "Coffee", "Dialed in the new grinder: 18 grams in, 36 grams out, about 28 seconds.")
        }
        val model = ScriptedModel(
            listOf(
                listOf(Step.Partial("I couldn't"), Step.Complete(AnswerPolicy.NOT_FOUND)),
                listOf(Step.Complete("- coffee\n- grinder, beans.")),
                listOf(Step.Partial("18 grams in"), Step.Complete("18 grams in, 36 grams out [2].")),
            ),
        )
        val events = AskAgent(library, model, AskConfig(sourceLimit = 1)).ask("What's my espresso recipe?").toList()

        assertEquals(3, model.prompts.size)
        assertEquals("Question: What's my espresso recipe?", model.prompts[1])
        assertTrue(model.prompts[2].contains("[2] Coffee"), model.prompts[2])
        assertTrue(!model.prompts[2].contains("[1]"), "the retry only shows the passages the rewrite added")
        assertEquals(2, events.count { it == AskEvent.Searching })
        assertTrue(
            events.filterIsInstance<AskEvent.Answering>().none { it.text.startsWith("I couldn't") },
            "a possible abstention is held back while a retry may replace it",
        )
        val answer = assertIs<AskEvent.Answered>(events.last()).answer
        assertTrue(!answer.abstained)
        assertEquals(listOf("Coffee"), answer.citedSources.map { it.noteTitle })
        val rewrite = answer.toolCalls.single { it.tool == AskAgent.REWRITE_TOOL }
        assertEquals("coffee grinder beans", rewrite.arguments["query"])
        assertEquals(listOf(2), rewrite.sourceNumbers)
    }

    @Test
    fun abstentionStandsWhenTheRewriteFindsNothingNew() = runTest {
        val model = ScriptedModel(
            listOf(
                listOf(Step.Complete(AnswerPolicy.NOT_FOUND)),
                listOf(Step.Complete("blood type, medical")),
            ),
        )
        val events = AskAgent(library(), model).ask("What is my blood type?").toList()

        assertEquals(2, model.prompts.size, "every passage was already shown, so no second answer")
        assertEquals(1, events.count { it == AskEvent.Searching })
        val answer = assertIs<AskEvent.Answered>(events.last()).answer
        assertTrue(answer.abstained)
        assertEquals(AnswerPolicy.NOT_FOUND, answer.text)
        assertTrue(answer.toolCalls.single { it.tool == AskAgent.REWRITE_TOOL }.sourceNumbers.isEmpty())
    }

    @Test
    fun abstainingKeywordReplyIsNotUsedAsAQuery() = runTest {
        val model = ScriptedModel(listOf(listOf(Step.Complete(AnswerPolicy.NOT_FOUND))))
        val answer = assertIs<AskEvent.Answered>(
            AskAgent(library(), model, AskConfig(sourceLimit = 1)).ask("What is my blood type?").toList().last(),
        ).answer

        assertEquals(2, model.prompts.size, "answer, then the keyword request; no search or second answer")
        assertTrue(answer.abstained)
        assertTrue(answer.toolCalls.none { it.tool == AskAgent.REWRITE_TOOL })
    }

    @Test
    fun rewriteCanBeTurnedOff() = runTest {
        val model = ScriptedModel(listOf(listOf(Step.Partial("I couldn't"), Step.Complete(AnswerPolicy.NOT_FOUND))))
        val events = AskAgent(library(), model, AskConfig(rewriteOnAbstain = false)).ask("What is my blood type?").toList()

        assertEquals(1, model.prompts.size)
        assertEquals("I couldn't", events.filterIsInstance<AskEvent.Answering>().single().text)
        assertTrue(assertIs<AskEvent.Answered>(events.last()).answer.abstained)
    }

    @Test
    fun parsesKeywordReplies() {
        assertEquals("coffee grinder beans", Prompts.parseKeywords("- coffee\n- grinder, beans."))
        assertEquals("sleep screens", Prompts.parseKeywords("\"sleep\"; screens, sleep"))
        assertEquals(null, Prompts.parseKeywords(" , \n"))
    }

    @Test
    fun emptyLibraryAnswersWithoutCallingTheModel() = runTest {
        val model = ScriptedModel(listOf(listOf(Step.Complete("never"))))
        val answer = assertIs<AskEvent.Answered>(AskAgent(testLibrary(), model).ask("anything at all").toList().last()).answer
        assertEquals(AnswerPolicy.NO_NOTES, answer.text)
        assertTrue(answer.abstained)
        assertTrue(model.prompts.isEmpty())
    }

    @Test
    fun cancellingCollectionCancelsGeneration() = runTest {
        val model = ScriptedModel(listOf(listOf(Step.Partial("Partial"))))
        val session = model.openSession("instructions", emptyList())
        assertEquals(ModelEvent.Partial("Partial"), session.responses("prompt").first())
        testScheduler.advanceUntilIdle()
        assertEquals(1, model.cancelCount)
    }

    @Test
    fun promptRespectsSourceBudget() {
        val long = Source(1, "n", "Long", "n#0", "word ".repeat(2_000), "2026-01-01")
        val prompt = Prompts.question("q", listOf(long, long.copy(number = 2)))
        assertTrue(prompt.length < Prompts.SOURCE_BUDGET_CHARS + 100)
        assertTrue(!prompt.contains("[2]"), "the second source does not fit")
    }
}
