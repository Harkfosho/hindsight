package dev.harkirat.hindsight.eval

import dev.harkirat.hindsight.core.Dates
import dev.harkirat.hindsight.notes.Note
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class EvalNote(val id: String, val title: String, val date: String, val body: String) {
    fun toNote(): Note {
        val (year, month, day) = date.split('-').map { it.toInt() }
        val time = Dates.epochMillis(year, month, day)
        return Note(id, title, body, time, time)
    }
}

/**
 * One question. [relevant] lists the note ids that contain the answer (empty means unanswerable:
 * the right behaviour is to abstain). [facts] are the key facts a correct answer must mention; each
 * fact is a list of acceptable spellings, matched case-insensitively.
 */
@Serializable
data class EvalQuestion(
    val id: String,
    val question: String,
    val relevant: List<String>,
    val facts: List<List<String>> = emptyList(),
    val category: String = "lookup",
) {
    val answerable: Boolean get() = relevant.isNotEmpty()
}

@Serializable
data class EvalDataset(val name: String, val notes: List<EvalNote>, val questions: List<EvalQuestion>) {
    fun validate(): List<String> {
        val ids = notes.map { it.id }.toSet()
        val problems = ArrayList<String>()
        if (ids.size != notes.size) problems.add("Duplicate note ids")
        if (questions.map { it.id }.toSet().size != questions.size) problems.add("Duplicate question ids")
        questions.forEach { q ->
            q.relevant.filter { it !in ids }.forEach { problems.add("${q.id} references unknown note $it") }
            if (q.answerable && q.facts.isEmpty()) problems.add("${q.id} is answerable but lists no facts")
        }
        return problems
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = false }

        fun parse(text: String): EvalDataset = json.decodeFromString(serializer(), text)
    }
}
