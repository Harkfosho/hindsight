package dev.harkirat.hindsight

import dev.harkirat.hindsight.agent.Answer
import dev.harkirat.hindsight.agent.AnswerSegment
import dev.harkirat.hindsight.agent.AskEvent
import dev.harkirat.hindsight.agent.Source
import dev.harkirat.hindsight.core.Dates
import dev.harkirat.hindsight.eval.EvalDataset
import dev.harkirat.hindsight.eval.EvalNote
import dev.harkirat.hindsight.eval.EvalQuestion
import dev.harkirat.hindsight.eval.EvalRunner
import dev.harkirat.hindsight.eval.Grounding
import dev.harkirat.hindsight.model.AvailabilityStatus
import dev.harkirat.hindsight.model.ExtractiveModel
import dev.harkirat.hindsight.model.ModelAvailability
import dev.harkirat.hindsight.model.ModelError
import dev.harkirat.hindsight.model.ModelErrorKind
import dev.harkirat.hindsight.notes.EmbeddingCodec
import dev.harkirat.hindsight.notes.InMemoryNoteStore
import dev.harkirat.hindsight.notes.Note
import dev.harkirat.hindsight.notes.NoteLibrary
import dev.harkirat.hindsight.retrieval.FusionWeights
import dev.harkirat.hindsight.retrieval.HashingEmbedder
import dev.harkirat.hindsight.retrieval.RetrievalMode
import dev.harkirat.hindsight.ui.AskController
import dev.harkirat.hindsight.ui.AskPhase
import dev.harkirat.hindsight.ui.AskState
import dev.harkirat.hindsight.ui.NoteDraft
import dev.harkirat.hindsight.ui.NotesListController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NoteLibraryTest {
    @Test
    fun saveUpdateAndDeleteKeepSearchInSync() = runTest {
        val clock = FixedClock(100)
        val library = testLibrary(clock = clock)
        val created = library.save(null, "  Garden ", "Planted tomatoes and basil.")
        assertEquals("id-1", created.id)
        assertEquals("Garden", created.title)
        assertEquals(created.id, library.searchNotes("tomatoes").single().chunk.noteId)

        clock.now = 200
        val updated = library.save(created.id, "Garden", "Pulled the beans after mildew.")
        assertEquals(100, updated.createdAt)
        assertEquals(200, updated.updatedAt)
        assertTrue(library.search("tomatoes", RetrievalMode.LEXICAL).isEmpty(), "old text is no longer indexed")
        assertEquals(1, library.searchNotes("mildew").size)

        library.delete(created.id)
        assertTrue(library.notes.value.isEmpty())
        assertTrue(library.search("mildew").isEmpty())
    }

    @Test
    fun loadReEmbedsChunksFromAnotherModel() = runTest {
        val store = InMemoryNoteStore()
        val embedder = CountingEmbedder("model-a")
        val first = NoteLibrary(store, embedder, FixedClock(), SequentialIds(), ioDispatcher = Dispatchers.Default)
        first.save(null, "Coffee", "18 grams in, 36 grams out.")
        val callsAfterSave = embedder.calls

        NoteLibrary(store, embedder, FixedClock(), SequentialIds(), ioDispatcher = Dispatchers.Default).load()
        assertEquals(callsAfterSave, embedder.calls, "same model: nothing re-embedded")

        embedder.modelId = "model-b"
        val reloaded = NoteLibrary(store, embedder, FixedClock(), SequentialIds(), ioDispatcher = Dispatchers.Default)
        reloaded.load()
        assertTrue(embedder.calls > callsAfterSave)
        assertTrue(store.allChunks().all { it.embeddingModel == "model-b" })
        assertTrue(reloaded.isLoaded.value)
    }

    @Test
    fun noteDerivesTitleAndPreview() {
        val note = Note("n", "", "\n  First line here\nSecond line", 0, 0)
        assertEquals("First line here", note.displayTitle)
        assertEquals("First line here Second line", note.preview)
        assertEquals(Note.UNTITLED, Note("n", " ", " ", 0, 0).displayTitle)
    }

    @Test
    fun embeddingCodecRoundTrips() {
        val vector = floatArrayOf(0f, -1.5f, 3.25f, Float.MIN_VALUE)
        assertContentEquals(vector, EmbeddingCodec.decode(EmbeddingCodec.encode(vector)))
    }

    @Test
    fun datesFormatInUtc() {
        assertEquals("2026-12-07", Dates.isoDate(Dates.epochMillis(2026, 12, 7)))
        assertEquals("2024-02-29", Dates.isoDate(Dates.epochMillis(2024, 2, 29)))
        assertEquals("1969-12-31", Dates.isoDate(-1))
    }
}

class SharedStateTest {
    @Test
    fun notesListFiltersByQuery() = runTest {
        val library = testLibrary()
        library.load()
        library.save(null, "Garden", "tomatoes")
        library.save(null, "Coffee", "grinder settings")
        val controller = NotesListController(library, backgroundScope)
        controller.setQuery("GRIND")
        val state = controller.state.first { it.query == "GRIND" && it.totalCount == 2 }
        assertEquals(listOf("Coffee"), state.rows.map { it.title })
        controller.setQuery("nothing matches")
        assertTrue(controller.state.first { it.query == "nothing matches" }.hasNoMatches)
    }

    @Test
    fun draftTracksDirtyAndSaveable() {
        val draft = NoteDraft.from(null)
        assertTrue(draft.isNew)
        assertTrue(!draft.canSave)
        assertTrue(draft.withTitle("   ").isDirty && !draft.withTitle("   ").canSave)
        val existing = NoteDraft.from(Note("n", "T", "B", 0, 0))
        assertTrue(!existing.isDirty)
        assertTrue(existing.withBody("B2").canSave)
        assertTrue(!existing.withBody("B2").withBody("B").isDirty)
    }

    @Test
    fun askReducerFollowsTheEventStream() {
        val source = Source(1, "n", "Note", "n#0", "text", "")
        var state = AskState(question = "q")
        state = AskController.reduce(state, AskEvent.Searching)
        assertEquals(AskPhase.SEARCHING, state.phase)
        state = AskController.reduce(state, AskEvent.SourcesFound(listOf(source)))
        state = AskController.reduce(state, AskEvent.Answering("A", listOf(AnswerSegment.Text("A"))))
        assertEquals(AskPhase.ANSWERING, state.phase)
        assertTrue(state.isBusy)
        val answer = Answer("A [1]", listOf(AnswerSegment.Text("A"), AnswerSegment.Citation(1, "n", "Note")), listOf(source), listOf(source), emptyList(), false, emptyList())
        state = AskController.reduce(state, AskEvent.Answered(answer))
        assertEquals(AskPhase.ANSWERED, state.phase)
        assertEquals(listOf(source), state.citedSources)
        assertNull(state.errorMessage)

        val unavailable = ModelAvailability(AvailabilityStatus.MODEL_NOT_READY, "downloading")
        val fallback = AskController.reduce(AskState(), AskEvent.SearchOnly(unavailable, listOf(source, source.copy(number = 2))))
        assertEquals(AskPhase.SEARCH_ONLY, fallback.phase)
        assertEquals(1, fallback.sources.size, "one result per note")
    }

    @Test
    fun askControllerRunsEndToEndWithTheBaselineModel() = runTest {
        val core = HindsightCore(InMemoryNoteStore(), HashingEmbedder(), ExtractiveModel(), FixedClock(), SequentialIds())
        core.addSampleNotes()
        core.ask.submit("What did I decide about the apartment?")
        val done = core.ask.state.first { it.phase == AskPhase.ANSWERED }
        assertTrue(done.citedSources.any { it.noteId == "sample-move" }, "cites the apartment note: $done")
        assertTrue(done.segments.any { it is AnswerSegment.Citation })
        core.close()
    }

    @Test
    fun deletingANoteWhileAnswerIsStreamingEndsTheAnswer() = runTest {
        val core = HindsightCore(InMemoryNoteStore(), HashingEmbedder(), ExtractiveModel(tokenDelayMillis = 20), FixedClock(), SequentialIds())
        core.addSampleNotes()
        core.ask.submit("What did I decide about the apartment?")
        core.ask.state.first { it.phase == AskPhase.ANSWERING }

        core.library.delete("sample-move")

        val finished = core.ask.state.first { !it.isBusy }
        assertNull(core.note("sample-move"), "the deleted note is gone")
        assertTrue(finished.phase != AskPhase.FAILED, "a delete mid-answer must not fail the answer: $finished")
        core.close()
    }

    @Test
    fun editingANoteWhileAnswerIsStreamingEndsTheAnswer() = runTest {
        val core = HindsightCore(InMemoryNoteStore(), HashingEmbedder(), ExtractiveModel(tokenDelayMillis = 20), FixedClock(), SequentialIds())
        core.addSampleNotes()
        core.ask.submit("What did I decide about the apartment?")
        core.ask.state.first { it.phase == AskPhase.ANSWERING }

        core.library.save("sample-move", "Apartment decision (edited)", "Changed mind: the bigger place after all.")

        val finished = core.ask.state.first { !it.isBusy }
        assertEquals("Apartment decision (edited)", core.note("sample-move")?.title)
        assertTrue(finished.phase != AskPhase.FAILED, "an edit mid-answer must not fail the answer: $finished")
        core.close()
    }
}

class EvalTest {
    @Test
    fun groundingFlagsUncitedAndUnsupportedSentences() {
        val sources = listOf(Source(1, "n", "Apartment", "n#0", "We chose the smaller place in Normal Heights.", ""))
        val checks = Grounding.check("You chose Normal Heights [1]. You bought a boat [1]. The weather was nice.", sources)
        assertEquals(listOf(true, false, false), checks.map { it.supported })
        assertEquals(listOf(1), checks[0].cited)
    }

    @Test
    fun runnerScoresASmallDataset() = runTest {
        val dataset = EvalDataset(
            name = "tiny",
            notes = listOf(
                EvalNote("a", "Apartment", "2026-09-14", "We decided on the smaller place in Normal Heights."),
                EvalNote("b", "Garden", "2026-04-20", "Planted Sungold tomatoes and basil."),
            ),
            questions = listOf(
                EvalQuestion("q1", "Which tomatoes did I plant?", listOf("b"), listOf(listOf("Sungold"))),
                EvalQuestion("q2", "What is my blood type?", emptyList()),
            ),
        )
        val report = EvalRunner(dataset, HashingEmbedder(), ExtractiveModel()).run(null)
        assertEquals(3, report.retrieval.count { !it.isSweep })
        val sweepRows = EvalRunner.SEMANTIC_WEIGHT_SWEEP.count { it != FusionWeights.DEFAULT.semantic }
        assertEquals(sweepRows, report.retrieval.count { it.isSweep })
        assertTrue(report.retrieval.all { it.recallAt1 == 1.0 })
        val answers = report.answers!!
        assertEquals(1.0, answers.factCoverage)
        assertEquals(1.0, answers.citationPrecision)
        assertEquals(1.0, answers.abstentionAccuracy)
        assertEquals(0, answers.errorCount)
    }

    @Test
    fun guardrailFailureGetsItsOwnKindAndMessage() {
        val refused = AskController.reduce(
            AskState(question = "q", phase = AskPhase.ANSWERING),
            AskEvent.Failed(ModelError(ModelErrorKind.GUARDRAIL_VIOLATION, "raw adapter text"), emptyList()),
        )
        assertEquals(AskPhase.FAILED, refused.phase)
        assertEquals(ModelErrorKind.GUARDRAIL_VIOLATION, refused.errorKind)
        assertEquals(AskController.GUARDRAIL_MESSAGE, refused.errorMessage)

        val other = AskController.reduce(AskState(), AskEvent.Failed(ModelError(ModelErrorKind.OTHER, "The model stopped."), emptyList()))
        assertEquals(ModelErrorKind.OTHER, other.errorKind)
        assertEquals("The model stopped.", other.errorMessage)
    }

    @Test
    fun datasetValidationCatchesBadReferences() {
        val bad = EvalDataset("bad", emptyList(), listOf(EvalQuestion("q", "?", listOf("missing"))))
        assertEquals(2, bad.validate().size)
    }
}
