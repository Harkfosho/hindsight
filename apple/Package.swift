// swift-tools-version: 6.2
import PackageDescription

// Apple-platform implementations of the shared core's model and embedding interfaces, plus the
// macOS evaluation CLI. `Shared.xcframework` is built by Gradle: run `scripts/build-shared.sh` first.
let package = Package(
    name: "HindsightApple",
    platforms: [.iOS("27.0"), .macOS("26.0")],
    products: [
        .library(name: "HindsightApple", targets: ["HindsightApple"]),
        .executable(name: "hindsight-eval", targets: ["HindsightEval"]),
    ],
    targets: [
        .binaryTarget(name: "Shared", path: "Frameworks/Shared.xcframework"),
        .target(
            name: "HindsightApple",
            dependencies: ["Shared"],
            linkerSettings: [.linkedLibrary("sqlite3")]
        ),
        .executableTarget(name: "HindsightEval", dependencies: ["HindsightApple", "Shared"]),
        .testTarget(name: "HindsightAppleTests", dependencies: ["HindsightApple", "Shared"]),
    ],
    swiftLanguageModes: [.v6]
)
