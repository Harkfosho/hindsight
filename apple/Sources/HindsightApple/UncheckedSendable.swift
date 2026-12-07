/// Carries a Kotlin object across a concurrency boundary.
///
/// Kotlin/Native objects are not `Sendable` to the Swift compiler, but under the Kotlin/Native
/// memory model they may be used from any thread. The shared core's types that cross threads
/// (tools, observers, the library's search snapshot) are immutable or synchronise internally,
/// which is what makes this wrapper sound for them. Use it only for those.
package struct UncheckedSendable<Value>: @unchecked Sendable {
    package let value: Value

    package init(_ value: Value) {
        self.value = value
    }
}
