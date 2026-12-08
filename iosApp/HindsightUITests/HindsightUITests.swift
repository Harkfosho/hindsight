import XCTest

/// End-to-end flows on an in-memory store with the deterministic baseline model (see LaunchConfiguration).
final class HindsightUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    private func launch(_ extra: [String] = []) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-ui-testing"] + extra
        app.launch()
        return app
    }

    func testAskStreamsAnAnswerAndCitationOpensTheNote() {
        let app = launch()
        app.tabBars.buttons["Ask"].tap()

        let field = app.textFields["ask.field"]
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        field.tap()
        field.typeText("What did I decide about the apartment?")
        app.buttons["ask.submit"].tap()

        let source = app.buttons["ask.source.sample-move"]
        XCTAssertTrue(source.waitForExistence(timeout: 10), "the cited note is listed under the answer")
        XCTAssertTrue(app.staticTexts["ask.answer"].exists)

        source.tap()
        XCTAssertTrue(app.textFields["editor.title"].waitForExistence(timeout: 5))
        XCTAssertEqual(app.textFields["editor.title"].value as? String, "Apartment decision")
    }

    func testCreateNoteThenFindItFromAsk() {
        let app = launch(["-empty"])
        XCTAssertTrue(app.staticTexts["No Notes Yet"].waitForExistence(timeout: 5))
        app.buttons["notes.new"].tap()

        let title = app.textFields["editor.title"]
        XCTAssertTrue(title.waitForExistence(timeout: 5))
        title.typeText("Bike repair")
        app.textViews["editor.body"].tap()
        app.textViews["editor.body"].typeText("The mechanic said the chain needs replacing before the century ride.")
        app.buttons["editor.save"].tap()

        XCTAssertTrue(app.staticTexts["Bike repair"].waitForExistence(timeout: 5))

        app.tabBars.buttons["Ask"].tap()
        let field = app.textFields["ask.field"]
        field.tap()
        field.typeText("What did the mechanic say about the chain?")
        app.buttons["ask.submit"].tap()
        XCTAssertTrue(app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'ask.source.'")).firstMatch.waitForExistence(timeout: 10))
    }

    func testSearchOnlyFallbackWhenAppleIntelligenceIsOff() {
        let app = launch(["-model-unavailable"])
        app.tabBars.buttons["Ask"].tap()
        XCTAssertTrue(app.otherElements["ask.unavailable"].waitForExistence(timeout: 5) || app.staticTexts["Answers are off"].exists)

        let field = app.textFields["ask.field"]
        field.tap()
        field.typeText("When is my half marathon?")
        app.buttons["ask.submit"].tap()

        XCTAssertTrue(app.staticTexts["Matching notes"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.buttons["ask.source.sample-run"].exists)
        XCTAssertFalse(app.staticTexts["ask.answer"].exists, "no generated answer without the model")
    }

    func testGuardrailRefusalShowsAClearMessageAndTheMatchingNotes() {
        let app = launch(["-model-guardrail"])
        app.tabBars.buttons["Ask"].tap()

        let field = app.textFields["ask.field"]
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        field.tap()
        field.typeText("When is my half marathon?")
        app.buttons["ask.submit"].tap()

        let refusal = app.staticTexts.containing(NSPredicate(format: "label CONTAINS 'declined to answer this one'")).firstMatch
        XCTAssertTrue(refusal.waitForExistence(timeout: 5), "the refusal is explained, not shown as a generic error")
        XCTAssertTrue(app.staticTexts["Matching notes"].exists)
        XCTAssertTrue(app.buttons["ask.source.sample-run"].exists, "the notes that matched stay reachable")
    }

    func testDeleteNoteBySwiping() {
        let app = launch()
        let row = app.staticTexts["Gift ideas"]
        XCTAssertTrue(row.waitForExistence(timeout: 5))
        row.swipeLeft()
        app.buttons["Delete"].tap()
        XCTAssertFalse(row.waitForExistence(timeout: 2))
    }
}
