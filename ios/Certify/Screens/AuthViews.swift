import SwiftUI

enum AuthStep: Hashable {
    case register
    case verify(String)
    case forgot
    case server
}

struct AuthFlow: View {
    @State private var path = NavigationPath()

    var body: some View {
        NavigationStack(path: $path) {
            LoginView(path: $path)
                .navigationDestination(for: AuthStep.self) { step in
                    switch step {
                    case .register: RegisterView(path: $path)
                    case .verify(let email): VerifyEmailView(email: email)
                    case .forgot: ForgotPasswordView()
                    case .server: ServerView()
                    }
                }
        }
    }
}

struct AuthScroll<Content: View>: View {
    @ViewBuilder let content: Content

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) { content }
                .padding(20)
        }
        .background(Palette.ground)
        .scrollDismissesKeyboard(.interactively)
    }
}

struct LoginView: View {
    @EnvironmentObject var state: AppState
    @Binding var path: NavigationPath
    @State private var email = ""
    @State private var password = ""
    @State private var error: String? = nil
    @State private var loading = false

    var body: some View {
        AuthScroll {
            HStack(spacing: 12) {
                RoundedRectangle(cornerRadius: 12).fill(Palette.primary).frame(width: 44, height: 44)
                    .overlay(Image(systemName: "gift").font(.system(size: 22, weight: .semibold)).foregroundStyle(.white))
                Text("Certify").font(Typo.display).foregroundStyle(Palette.ink900)
            }
            .padding(.top, 24)
            Text("Вход").font(Typo.screen)
            Text("Покупайте и продавайте подарочные сертификаты с безопасной сделкой").font(Typo.secondary).foregroundStyle(Palette.ink600)
            FieldView(label: "E-mail", text: $email, placeholder: "you@example.com", keyboard: .emailAddress)
            FieldView(label: "Пароль", text: $password, secure: true)
            ErrorBanner(message: error)
            PrimaryButton(title: "Войти", loading: loading, enabled: !email.isEmpty && !password.isEmpty) {
                Task { await login() }
            }
            SecondaryButton(title: "Создать аккаунт") { path.append(AuthStep.register) }
            Button("Забыли пароль?") { path.append(AuthStep.forgot) }
                .font(Typo.bodyStrong).frame(maxWidth: .infinity)
            Button("Смотреть каталог без входа") { state.guest = true }
                .font(Typo.secondary).foregroundStyle(Palette.ink600).frame(maxWidth: .infinity)
            Button("Сервер: \(state.api.baseURL)") { path.append(AuthStep.server) }
                .font(Typo.caption).foregroundStyle(Palette.ink500).frame(maxWidth: .infinity)
        }
        .toolbar(.hidden, for: .navigationBar)
    }

    private func login() async {
        loading = true
        error = nil
        defer { loading = false }
        let mail = email.trimmingCharacters(in: .whitespaces)
        do {
            try await state.api.login(email: mail, password: password)
            await state.loadMe()
        } catch let e as APIError where e.code == "email_not_verified" {
            try? await state.api.resendEmail(mail)
            path.append(AuthStep.verify(mail))
        } catch {
            self.error = error.localizedDescription
        }
    }
}

struct RegisterView: View {
    @EnvironmentObject var state: AppState
    @Binding var path: NavigationPath
    @State private var email = ""
    @State private var password = ""
    @State private var referral = ""
    @State private var accept = false
    @State private var error: String? = nil
    @State private var loading = false

    var body: some View {
        AuthScroll {
            Text("Пароль — не короче 8 символов, с буквами и цифрами").font(Typo.secondary).foregroundStyle(Palette.ink600)
            FieldView(label: "E-mail", text: $email, keyboard: .emailAddress)
            FieldView(label: "Пароль", text: $password, secure: true)
            FieldView(label: "Код приглашения (необязательно)", text: $referral, placeholder: "ANA7K2")
            Toggle(isOn: $accept) {
                Text("Принимаю условия сервиса и политику обработки персональных данных").font(Typo.secondary)
            }
            .tint(Palette.primary)
            ErrorBanner(message: error)
            PrimaryButton(title: "Получить код на e-mail", loading: loading, enabled: accept && !email.isEmpty && !password.isEmpty) {
                Task {
                    loading = true
                    defer { loading = false }
                    do {
                        let mail = email.trimmingCharacters(in: .whitespaces)
                        try await state.api.register(email: mail, password: password, referral: referral.uppercased())
                        path.append(AuthStep.verify(mail))
                    } catch {
                        self.error = error.localizedDescription
                    }
                }
            }
        }
        .screenTitle("Регистрация")
    }
}

struct VerifyEmailView: View {
    @EnvironmentObject var state: AppState
    let email: String
    @State private var code = ""
    @State private var error: String? = nil
    @State private var info: String? = nil
    @State private var loading = false

    var body: some View {
        AuthScroll {
            Text("Мы отправили 6-значный код на \(email). В тестовом стенде письма приходят в Mailpit: http://localhost:8025")
                .font(Typo.secondary).foregroundStyle(Palette.ink600)
            FieldView(label: "Код из письма", text: $code, keyboard: .numberPad)
            ErrorBanner(message: error)
            if let info { BannerView(tone: .trust, title: info, icon: nil) }
            PrimaryButton(title: "Подтвердить", loading: loading, enabled: code.count == 6) {
                Task {
                    loading = true
                    defer { loading = false }
                    do {
                        try await state.api.verifyEmail(email: email, code: code)
                        await state.loadMe()
                    } catch {
                        self.error = error.localizedDescription
                    }
                }
            }
            SecondaryButton(title: "Отправить код ещё раз") {
                Task {
                    do {
                        try await state.api.resendEmail(email)
                        info = "Новый код отправлен"
                    } catch {
                        self.error = error.localizedDescription
                    }
                }
            }
        }
        .screenTitle("Подтверждение e-mail")
    }
}

struct ForgotPasswordView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    @State private var email = ""
    @State private var code = ""
    @State private var password = ""
    @State private var sent = false
    @State private var done = false
    @State private var error: String? = nil
    @State private var loading = false

    var body: some View {
        AuthScroll {
            Text("После смены пароля все сессии будут завершены").font(Typo.secondary).foregroundStyle(Palette.ink600)
            FieldView(label: "E-mail", text: $email, keyboard: .emailAddress)
            if sent {
                FieldView(label: "Код из письма", text: $code, keyboard: .numberPad)
                FieldView(label: "Новый пароль", text: $password, secure: true)
            }
            ErrorBanner(message: error)
            if done {
                BannerView(tone: .trust, title: "Пароль изменён", text: "Войдите с новым паролем")
                PrimaryButton(title: "Ко входу") { dismiss() }
            } else {
                PrimaryButton(title: sent ? "Сменить пароль" : "Получить код", loading: loading, enabled: !email.isEmpty) {
                    Task {
                        loading = true
                        error = nil
                        defer { loading = false }
                        do {
                            let mail = email.trimmingCharacters(in: .whitespaces)
                            if sent {
                                try await state.api.resetPassword(email: mail, code: code, password: password)
                                done = true
                            } else {
                                try await state.api.forgotPassword(mail)
                                sent = true
                            }
                        } catch {
                            self.error = error.localizedDescription
                        }
                    }
                }
            }
        }
        .screenTitle("Восстановление пароля")
    }
}

struct PhoneView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    @State private var phone = "+7"
    @State private var code = ""
    @State private var sent = false
    @State private var error: String? = nil
    @State private var loading = false

    var body: some View {
        AuthScroll {
            Text("Покупать и продавать можно только с подтверждённым номером. SMS в тестовом стенде приходят в Mailpit.")
                .font(Typo.secondary).foregroundStyle(Palette.ink600)
            FieldView(label: "Номер телефона", text: $phone, keyboard: .phonePad)
            if sent { FieldView(label: "Код из SMS", text: $code, keyboard: .numberPad) }
            ErrorBanner(message: error)
            PrimaryButton(title: sent ? "Подтвердить" : "Получить код", loading: loading) {
                Task {
                    loading = true
                    error = nil
                    defer { loading = false }
                    let normalized = "+" + phone.filter(\.isNumber)
                    do {
                        if sent {
                            try await state.api.verifyPhone(normalized, code: code)
                            await state.loadMe()
                            dismiss()
                        } else {
                            try await state.api.sendPhoneCode(normalized)
                            sent = true
                        }
                    } catch {
                        self.error = error.localizedDescription
                    }
                }
            }
            if sent { SecondaryButton(title: "Отправить код ещё раз") { sent = false; code = "" } }
        }
        .screenTitle("Подтверждение телефона")
    }
}

struct ServerView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    @State private var url = ""

    var body: some View {
        AuthScroll {
            Text("Симулятор iOS: http://localhost:8000. iPhone в той же Wi‑Fi сети: http://<IP Mac>:8000")
                .font(Typo.secondary).foregroundStyle(Palette.ink600)
            FieldView(label: "URL бэкенда", text: $url, keyboard: .URL)
            PrimaryButton(title: "Сохранить") {
                state.api.baseURL = url
                dismiss()
            }
        }
        .screenTitle("Адрес сервера")
        .onAppear { url = state.api.baseURL }
    }
}
