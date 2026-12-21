import SwiftUI

struct BadgeView: View {
    let text: String
    let tone: Tone

    var body: some View {
        Text(text)
            .font(Typo.caption)
            .foregroundStyle(tone.colors.1)
            .padding(.horizontal, 10)
            .padding(.vertical, 4)
            .background(tone.colors.0, in: Capsule())
            .lineLimit(1)
    }
}

struct StatusBadge: View {
    let map: [String: (String, Tone)]
    let status: String

    var body: some View {
        let item = map[status] ?? (status, .neutral)
        BadgeView(text: item.0, tone: item.1)
    }
}

struct StoreTile: View {
    let store: Store
    var size: CGFloat = 48

    var body: some View {
        RoundedRectangle(cornerRadius: 12)
            .fill(Color(hex: store.brandColor ?? "141826"))
            .frame(width: size, height: size)
            .overlay(
                Text(Fmt.initials(store.name))
                    .font(.custom("Manrope", size: size * 0.3).weight(.heavy))
                    .foregroundStyle(.white)
            )
    }
}

struct AvatarView: View {
    let name: String
    var size: CGFloat = 44

    var body: some View {
        Circle()
            .fill(Palette.primary50)
            .frame(width: size, height: size)
            .overlay(Text(String(name.prefix(1)).uppercased()).font(Typo.bodyStrong).foregroundStyle(Palette.primary))
    }
}

struct CardBox<Content: View>: View {
    var padding: CGFloat = 16
    @ViewBuilder let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 0) { content }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(padding)
            .background(Color.white, in: RoundedRectangle(cornerRadius: 16))
            .shadow(color: Palette.ink900.opacity(0.06), radius: 8, x: 0, y: 4)
    }
}

struct PrimaryButton: View {
    let title: String
    var color: Color = Palette.primary
    var loading = false
    var enabled = true
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            ZStack {
                if loading { ProgressView().tint(.white) } else { Text(title).font(Typo.button) }
            }
            .frame(maxWidth: .infinity, minHeight: 52)
            .foregroundStyle(.white)
            .background(color.opacity(enabled ? 1 : 0.4), in: RoundedRectangle(cornerRadius: 12))
        }
        .disabled(!enabled || loading)
    }
}

struct SecondaryButton: View {
    let title: String
    var color: Color = Palette.primary
    var enabled = true
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(title)
                .font(Typo.button)
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity, minHeight: 52)
                .foregroundStyle(color.opacity(enabled ? 1 : 0.4))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(color.opacity(enabled ? 1 : 0.4), lineWidth: 1.5))
        }
        .disabled(!enabled)
    }
}

struct ChipView: View {
    let title: String
    let selected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(title)
                .font(Typo.body.weight(.medium))
                .padding(.horizontal, 16)
                .frame(height: 40)
                .foregroundStyle(selected ? .white : Palette.ink900)
                .background(selected ? Palette.ink900 : .white, in: Capsule())
                .overlay(Capsule().stroke(selected ? Palette.ink900 : Palette.line, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }
}

struct FieldView: View {
    let label: String
    @Binding var text: String
    var placeholder = ""
    var keyboard: UIKeyboardType = .default
    var secure = false
    var multiline = false

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label).font(Typo.secondary.weight(.medium)).foregroundStyle(Palette.ink900)
            Group {
                if secure {
                    SecureField(placeholder, text: $text)
                } else if multiline {
                    TextField(placeholder, text: $text, axis: .vertical).lineLimit(3...6)
                } else {
                    TextField(placeholder, text: $text)
                }
            }
            .font(Typo.body)
            .keyboardType(keyboard)
            .textInputAutocapitalization(.never)
            .autocorrectionDisabled()
            .padding(.horizontal, 16)
            .padding(.vertical, multiline ? 14 : 0)
            .frame(minHeight: 52)
            .background(Color.white, in: RoundedRectangle(cornerRadius: 8))
            .overlay(RoundedRectangle(cornerRadius: 8).stroke(Palette.line, lineWidth: 1))
        }
    }
}

struct BannerView: View {
    let tone: Tone
    let title: String
    var text: String? = nil
    var icon: String? = "checkmark.shield"
    var trailing: String? = nil

    var body: some View {
        HStack(alignment: .center, spacing: 12) {
            if let icon { Image(systemName: icon).font(.system(size: 20)) }
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(Typo.bodyStrong)
                if let text, !text.isEmpty { Text(text).font(Typo.secondary) }
            }
            Spacer(minLength: 0)
            if let trailing { Text(trailing).font(Typo.price.monospacedDigit()) }
        }
        .foregroundStyle(tone.colors.1)
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(tone.colors.0, in: RoundedRectangle(cornerRadius: 12))
    }
}

struct ErrorBanner: View {
    let message: String?

    var body: some View {
        if let message { BannerView(tone: .danger, title: message, icon: nil) }
    }
}

struct StatBox: View {
    let label: String
    let value: String

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(label).font(Typo.caption).foregroundStyle(Palette.ink500)
            Text(value).font(Typo.bodyStrong).foregroundStyle(Palette.ink900).lineLimit(1).minimumScaleFactor(0.7)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(Palette.ground, in: RoundedRectangle(cornerRadius: 12))
    }
}

struct NumberedSteps: View {
    let steps: [String]

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            ForEach(Array(steps.enumerated()), id: \.offset) { index, step in
                HStack(alignment: .top, spacing: 12) {
                    Circle().fill(Palette.primary50).frame(width: 28, height: 28)
                        .overlay(Text("\(index + 1)").font(Typo.secondary.weight(.bold)).foregroundStyle(Palette.primary))
                    Text(step).font(Typo.secondary).foregroundStyle(Palette.ink600).padding(.top, 4)
                }
            }
        }
    }
}

struct EmptyStateView: View {
    let title: String
    let text: String

    var body: some View {
        VStack(spacing: 8) {
            Text(title).font(Typo.subtitle).foregroundStyle(Palette.ink900)
            Text(text).font(Typo.secondary).foregroundStyle(Palette.ink600).multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .padding(32)
    }
}

struct FactRow: View {
    let label: String
    let value: String

    var body: some View {
        HStack {
            Text(label).font(Typo.secondary).foregroundStyle(Palette.ink600)
            Spacer()
            Text(value).font(Typo.bodyStrong).foregroundStyle(Palette.ink900)
        }
        .padding(.vertical, 6)
    }
}

struct BottomBar<Content: View>: View {
    @ViewBuilder let content: Content

    var body: some View {
        VStack(spacing: 8) { content }
            .padding(.horizontal, 20)
            .padding(.vertical, 12)
            .background(Color.white.shadow(.drop(color: Palette.ink900.opacity(0.06), radius: 8, y: -2)))
    }
}

extension View {
    func screenTitle(_ title: String) -> some View {
        navigationTitle(title).navigationBarTitleDisplayMode(.inline)
    }
}
