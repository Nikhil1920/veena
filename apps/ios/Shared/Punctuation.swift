import Foundation

/// A key of the punctuation row: the `mark` it types and its spoken `name`.
struct PunctuationKey: Identifiable, Hashable {
    let mark: String
    let name: String

    var id: String { mark }

    init(_ mark: String, _ name: String) {
        self.mark = mark
        self.name = name
    }
}

/// The punctuation row's keys, and where the marks go. Mirrors
/// veena-android's data/Punctuation.kt: same marks, same order.
enum Punctuation {
    private static let fullStop = PunctuationKey(".", "Full stop")
    private static let comma = PunctuationKey(",", "Comma")
    private static let question = PunctuationKey("?", "Question mark")
    private static let exclamation = PunctuationKey("!", "Exclamation mark")
    private static let hyphen = PunctuationKey("-", "Hyphen")
    private static let colon = PunctuationKey(":", "Colon")
    private static let semicolon = PunctuationKey(";", "Semicolon")
    private static let quote = PunctuationKey("\"", "Quotation mark")
    private static let openBracket = PunctuationKey("(", "Open bracket")
    private static let closeBracket = PunctuationKey(")", "Close bracket")

    private static let common = [
        fullStop, comma, question, exclamation, hyphen,
        colon, semicolon, quote, openBracket, closeBracket,
    ]

    /// For scripts with their own sentence enders, which take the first keys.
    private static func withEnders(_ enders: PunctuationKey...) -> [PunctuationKey] {
        enders + [comma, question, exclamation, fullStop, hyphen, colon, semicolon, quote]
    }

    private static let danda = withEnders(
        PunctuationKey("।", "Purna viram"),
        PunctuationKey("॥", "Double danda")
    )

    private static let olChiki = withEnders(
        PunctuationKey("᱾", "Mucaad"),
        PunctuationKey("᱿", "Double mucaad")
    )

    private static let meetei = withEnders(PunctuationKey("꯫", "Cheikhei"))

    private static let persoArabic = [
        PunctuationKey("۔", "Full stop"),
        PunctuationKey("،", "Comma"),
        PunctuationKey("؟", "Question mark"),
        exclamation, hyphen, colon,
        PunctuationKey("؛", "Semicolon"),
        quote, openBracket, closeBracket,
    ]

    /// The row for a dictation language, in the script its model writes:
    /// Sindhi comes out in Devanagari, Manipuri in Meetei Mayek. At most ten
    /// keys, so the row fits a phone without scrolling.
    static func keys(forLanguage code: String?) -> [PunctuationKey] {
        switch code {
        case "as", "bn", "brx", "doi", "hi", "mai", "ne", "or", "pa", "sa", "sd": return danda
        case "sat": return olChiki
        case "mni": return meetei
        case "ks", "ur": return persoArabic
        default: return common
        }
    }

    /// Marks written straight after a word, with the space following them.
    private static let closingMarks: Set<String> = [
        ".", ",", "?", "!", ":", ";", ")", "।", "॥", "᱾", "᱿", "꯫", "۔", "،", "؟", "؛",
    ]

    /// True when `mark` belongs before the space `textBefore` ends in rather
    /// than after it. Every dictation ends in a space, so without this a full
    /// stop would come out as "word ." instead of "word. ".
    static func replacesSpace(_ mark: String, textBefore: String) -> Bool {
        guard textBefore.last == " ",
              let previous = textBefore.dropLast().last, !previous.isWhitespace else { return false }
        // The same key opens and closes a quotation; it closes one that is open.
        if mark == quote.mark { return hasOpenQuotation(textBefore) }
        return closingMarks.contains(mark)
    }

    /// True when dictated text needs a space between it and `textBefore`: not
    /// after a space or a new line, nor just inside a bracket or quotation.
    static func needsSpace(after textBefore: String) -> Bool {
        guard let last = textBefore.last, !last.isWhitespace, last != "(" else { return false }
        return last != "\"" || !hasOpenQuotation(textBefore)
    }

    private static func hasOpenQuotation(_ text: String) -> Bool {
        let line = text.split(separator: "\n", omittingEmptySubsequences: false).last ?? ""
        return line.filter { $0 == "\"" }.count % 2 == 1
    }
}
