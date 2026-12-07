package dev.harkirat.hindsight.core

import kotlin.uuid.Uuid

/** Injected time source so storage, ordering and tests stay deterministic. */
fun interface Clock {
    fun nowEpochMillis(): Long
}

object SystemClock : Clock {
    override fun nowEpochMillis(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()
}

/** Injected id source; tests and the eval dataset use fixed ids. */
fun interface IdGenerator {
    fun newId(): String
}

object UuidGenerator : IdGenerator {
    override fun newId(): String = Uuid.random().toString()
}
