import Foundation
import HindsightApple
import SwiftUI

/// Turns the shared core's answer segments into styled text with tappable citation links.
enum AnswerFormatter {
    static let scheme = "hindsight"

    static func noteURL(id: String) -> URL {
        var components = URLComponents()
        components.scheme = scheme
        components.host = "note"
        components.path = "/" + id
        return components.url!
    }

    /// The note id in a citation link, or nil for any other URL.
    static func noteId(from url: URL) -> String? {
        guard url.scheme == scheme, url.host() == "note" else { return nil }
        let id = String(url.path().dropFirst())
        return id.removingPercentEncoding.flatMap { $0.isEmpty ? nil : $0 }
    }

    static func attributed(_ segments: [AnswerSegment]) -> AttributedString {
        var result = AttributedString()
        for segment in segments {
            switch onEnum(of: segment) {
            case .text(let text):
                result += AttributedString(text.text)
            case .citation(let citation):
                var marker = AttributedString(" [\(citation.number)]")
                marker.link = noteURL(id: citation.noteId)
                marker.font = .body.weight(.semibold)
                result += marker
            }
        }
        return result
    }

    /// The answer as plain text without markers, for VoiceOver and sharing.
    static func plainText(_ segments: [AnswerSegment]) -> String {
        segments.compactMap { segment in
            if case .text(let text) = onEnum(of: segment) { return text.text }
            return nil
        }.joined()
    }
}
