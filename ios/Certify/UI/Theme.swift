import SwiftUI

extension Color {
    init(hex: String) {
        let clean = hex.trimmingCharacters(in: CharacterSet(charactersIn: "#"))
        var value: UInt64 = 0
        Scanner(string: clean).scanHexInt64(&value)
        self.init(
            red: Double((value >> 16) & 0xFF) / 255,
            green: Double((value >> 8) & 0xFF) / 255,
            blue: Double(value & 0xFF) / 255
        )
    }
}

enum Palette {
    static let primary = Color(hex: "3B3BD8")
    static let primary50 = Color(hex: "EEEEFD")
    static let trust = Color(hex: "0B7A55")
    static let trust50 = Color(hex: "E3F4EC")
    static let warning = Color(hex: "8A4B00")
    static let warning50 = Color(hex: "FDF0DC")
    static let danger = Color(hex: "C2272D")
    static let danger50 = Color(hex: "FDECEC")
    static let ink900 = Color(hex: "141826")
    static let ink600 = Color(hex: "4A5163")
    static let ink500 = Color(hex: "6B7183")
    static let line = Color(hex: "E3E5EC")
    static let ground = Color(hex: "F6F7FB")
    static let field = Color(hex: "ECEEF3")
    static let neutral50 = Color(hex: "EEF0F4")
}

enum Typo {
    static let display = Font.custom("Manrope", size: 28).weight(.heavy)
    static let screen = Font.custom("Manrope", size: 22).weight(.bold)
    static let price = Font.custom("Manrope", size: 22).weight(.heavy)
    static let subtitle = Font.custom("Inter", size: 18).weight(.semibold)
    static let body = Font.custom("Inter", size: 16)
    static let bodyStrong = Font.custom("Inter", size: 16).weight(.semibold)
    static let secondary = Font.custom("Inter", size: 14)
    static let caption = Font.custom("Inter", size: 12).weight(.semibold)
    static let button = Font.custom("Inter", size: 16).weight(.semibold)
}

enum Tone {
    case primary, trust, warning, danger, neutral, ink

    var colors: (Color, Color) {
        switch self {
        case .primary: return (Palette.primary50, Palette.primary)
        case .trust: return (Palette.trust50, Palette.trust)
        case .warning: return (Palette.warning50, Palette.warning)
        case .danger: return (Palette.danger50, Palette.danger)
        case .neutral: return (Palette.neutral50, Palette.ink600)
        case .ink: return (Palette.ink900, .white)
        }
    }
}
