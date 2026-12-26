package dev.harkirat.hindsight.android

import android.content.Context
import dev.harkirat.hindsight.AndroidStores
import dev.harkirat.hindsight.HindsightCore
import dev.harkirat.hindsight.agent.AskConfig
import dev.harkirat.hindsight.android.model.GeminiNanoAnswerModel
import dev.harkirat.hindsight.model.AnswerModel
import dev.harkirat.hindsight.model.ModelAvailability
import dev.harkirat.hindsight.notes.NoteStore
import dev.harkirat.hindsight.retrieval.HashingEmbedder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * The Android composition root: the shared core with Android's store and model injected.
 *
 * Embeddings use the shared [HashingEmbedder]: Android has no built-in sentence embedder to match
 * Apple's NLEmbedding, and retrieval is weighted toward BM25 anyway (semantic weight 0.1).
 */
class AppEnvironment(
    store: NoteStore,
    model: AnswerModel,
    /** What the Ask screen shows about the model, kept current while it downloads. */
    val availability: StateFlow<ModelAvailability>,
    /** Runs in the background after startup, e.g. to check for and download Gemini Nano. */
    private val prepareModel: suspend () -> Unit = {},
    /** Offer demo notes on the empty Notes screen. Only the in-memory test graph does; release hides it. */
    val offersSampleNotes: Boolean = false,
    /** Runs [prepareModel]; it outlives the activity, so a download survives rotation. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    val core: HindsightCore = HindsightCore(
        store = store,
        embedder = HashingEmbedder(dimension = EMBEDDING_DIMENSION),
        model = model,
        askConfig = AskConfig(),
    )

    private var modelPreparation: Job? = null

    /**
     * Loads the notes, then prepares the model without waiting for it: the UI is drawn when this
     * returns, and a Gemini Nano download can take minutes. [availability] reports its progress.
     */
    suspend fun start() {
        core.load()
        prepareModelInBackground()
    }

    /** Each activity recreation starts again, so skip this while an earlier preparation is running. */
    @Synchronized
    private fun prepareModelInBackground() {
        if (modelPreparation?.isActive == true) return
        modelPreparation = scope.launch { prepareModel() }
    }

    companion object {
        private const val EMBEDDING_DIMENSION: Int = 256
        private const val DATABASE_FILE: String = "hindsight.db"

        /** The real app: SQLite on disk and Gemini Nano. */
        fun production(context: Context, scope: CoroutineScope): AppEnvironment {
            val model = GeminiNanoAnswerModel(scope)
            return AppEnvironment(
                store = AndroidStores.persistent(context, DATABASE_FILE),
                model = model,
                availability = model.availabilityState,
                prepareModel = { model.refreshAvailability() },
                scope = scope,
            )
        }

        /** An in-memory graph with a fixed model, for UI tests and previews. */
        fun inMemory(model: AnswerModel): AppEnvironment =
            AppEnvironment(
                store = AndroidStores.inMemory(),
                model = model,
                availability = MutableStateFlow(model.availability()),
                offersSampleNotes = true,
            )
    }
}
