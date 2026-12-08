import Shared

// Kotlin classes are not Sendable to the Swift compiler. These two are safe to share across actors:
// - HindsightCore only exposes StateFlows, mutex-guarded suspend functions and immutable snapshots.
// - NoteDraft is an immutable Kotlin data class (every "change" returns a new copy).
extension HindsightCore: @retroactive @unchecked Sendable {}
extension NoteDraft: @retroactive @unchecked Sendable {}
