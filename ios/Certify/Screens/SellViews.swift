import SwiftUI

struct SellFlow: View {
    @EnvironmentObject var state: AppState
    @State private var step = 1
    @State private var store: Store? = nil
    @State private var code = ""
    @State private var pin = ""
    @State private var faceValue = ""
    @State private var balance = ""
    @State private var expires = Calendar.current.date(byAdding: .month, value: 6, to: Date()) ?? Date()
    @State private var price = ""
    @State private var result: CreateListingResult? = nil
    @StateObject private var photos = PhotoUploads()
    @State private var showPhone = false

    var body: some View {
        NavigationStack {
            Group {
                if let me = state.me, !me.phoneVerified {
                    VStack(alignment: .leading, spacing: 16) {
                        BannerView(tone: .warning, title: "Подтвердите телефон", text: "Продавать и покупать можно только с подтверждённым номером", icon: nil)
                        PrimaryButton(title: "Подтвердить телефон") { showPhone = true }
                        Spacer()
                    }
                    .padding(20)
                } else if let result {
                    SellResultView(result: result)
                } else {
                    VStack(spacing: 0) {
                        HStack(spacing: 6) {
                            ForEach(1...3, id: \.self) { i in
                                RoundedRectangle(cornerRadius: 2).fill(i <= step ? Palette.primary : Palette.line).frame(height: 4)
                            }
                        }
                        .padding(.horizontal, 20)
                        .padding(.vertical, 12)
                        switch step {
                        case 1:
                            StorePickStep { picked in
                                store = picked
                                step = 2
                            }
                        case 2:
                            if let store {
                                DetailsStep(store: store, code: $code, pin: $pin, faceValue: $faceValue, balance: $balance, expires: $expires, photos: photos) {
                                    if price.isEmpty, let bal = Fmt.kopecks(balance) {
                                        price = "\(Int((Double(bal) * 0.85 / 100).rounded()))"
                                    }
                                    step = 3
                                }
                            }
                        default:
                            if let store {
                                PriceStep(store: store, face: Fmt.kopecks(faceValue) ?? 0, balance: Fmt.kopecks(balance) ?? 0, price: $price) { onError in
                                    await submit(store: store, onError: onError)
                                }
                            }
                        }
                    }
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
            .background(Palette.ground)
            .navigationTitle("Продажа")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(step > 1 && result == nil ? "Назад" : "Закрыть") {
                        if step > 1 && result == nil { step -= 1 } else { state.showSell = false }
                    }
                }
                if result == nil && state.me?.phoneVerified == true {
                    ToolbarItem(placement: .topBarTrailing) { Text("Шаг \(step) из 3").font(Typo.secondary).foregroundStyle(Palette.ink600) }
                }
            }
            .navigationDestination(isPresented: $showPhone) { PhoneView() }
        }
    }

    private func submit(store: Store, onError: (String) -> Void) async {
        do {
            let trimmedCode = code.trimmingCharacters(in: .whitespaces)
            let trimmedPin = pin.trimmingCharacters(in: .whitespaces)
            result = try await state.api.createListing(
                storeId: store.id,
                code: trimmedCode.isEmpty ? nil : trimmedCode,
                pin: trimmedPin.isEmpty ? nil : trimmedPin,
                fileKey: photos.keys.first,
                faceValue: Fmt.kopecks(faceValue) ?? 0,
                balance: Fmt.kopecks(balance) ?? 0,
                expiresOn: Fmt.isoDay(expires),
                price: Fmt.kopecks(price) ?? 0
            )
        } catch let e as APIError {
            if e.code == "phone_not_verified" { showPhone = true }
            if ["duplicate_code", "code_format", "code_required", "pin_required"].contains(e.code) { step = 2 }
            onError(e.message)
        } catch {
            onError(error.localizedDescription)
        }
    }
}

private struct StorePickStep: View {
    @EnvironmentObject var state: AppState
    let onPick: (Store) -> Void
    @State private var query = ""
    @State private var stores: [Store]? = nil

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Какой сертификат продаём?").font(Typo.screen)
            FieldView(label: "Магазин", text: $query, placeholder: "Например, Ozon")
            if let stores {
                ScrollView {
                    LazyVStack(spacing: 8) {
                        ForEach(stores) { s in
                            Button { onPick(s) } label: {
                                CardBox(padding: 12) {
                                    HStack(spacing: 12) {
                                        StoreTile(store: s, size: 40)
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(s.name).font(Typo.bodyStrong).foregroundStyle(Palette.ink900)
                                            Text(Labels.category(s.category) + (s.autoVerification ? " · проверка за секунды" : " · проверка модератором"))
                                                .font(Typo.secondary).foregroundStyle(Palette.ink600)
                                        }
                                        Spacer()
                                    }
                                }
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.bottom, 24)
                }
            } else {
                ProgressView().frame(maxWidth: .infinity)
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 20)
        .task(id: query) {
            try? await Task.sleep(nanoseconds: 250_000_000)
            if Task.isCancelled { return }
            let q = query.trimmingCharacters(in: .whitespaces)
            stores = (try? await state.api.stores(q.isEmpty ? nil : q)) ?? []
        }
    }
}

private struct DetailsStep: View {
    let store: Store
    @Binding var code: String
    @Binding var pin: String
    @Binding var faceValue: String
    @Binding var balance: String
    @Binding var expires: Date
    @ObservedObject var photos: PhotoUploads
    let onNext: () -> Void
    @State private var error: String? = nil

    private var minDate: Date { Calendar.current.date(byAdding: .day, value: 7, to: Date()) ?? Date() }

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    HStack(spacing: 12) {
                        StoreTile(store: store, size: 40)
                        Text(store.name).font(Typo.subtitle)
                    }
                    BannerView(tone: .primary, title: "Код увидит только покупатель", text: "После оплаты. До этого он хранится в зашифрованном виде", icon: "lock")
                    FieldView(label: "Код сертификата", text: $code, placeholder: store.name == "М.Видео" ? "MV-0000-0000-0000" : "Как на сертификате")
                        .onChange(of: code) { _, v in if v != v.uppercased() { code = v.uppercased() } }
                    if store.hasPin {
                        FieldView(label: "PIN-код", text: $pin, keyboard: .numberPad, secure: true)
                    }
                    Text("Или загрузите фото / скриншот сертификата — тогда его проверит модератор").font(Typo.secondary).foregroundStyle(Palette.ink600)
                    PhotoAttachments(uploads: photos, purpose: "certificate", title: photos.keys.isEmpty ? "Загрузить фото сертификата" : "Заменить фото")
                    HStack(spacing: 12) {
                        FieldView(label: "Номинал, ₽", text: $faceValue, keyboard: .numberPad)
                        FieldView(label: "Остаток, ₽", text: $balance, keyboard: .numberPad)
                    }
                    .onChange(of: faceValue) { old, new in
                        if balance.isEmpty || balance == old { balance = new }
                    }
                    DatePicker("Действует до", selection: $expires, in: minDate..., displayedComponents: .date)
                        .font(Typo.body)
                        .environment(\.locale, Locale(identifier: "ru_RU"))
                    Text("Номинал от 500 до 50 000 ₽, до окончания срока — не меньше 7 дней").font(Typo.secondary).foregroundStyle(Palette.ink600)
                    ErrorBanner(message: error)
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 24)
            }
            .scrollDismissesKeyboard(.interactively)
            BottomBar {
                PrimaryButton(title: "Дальше", enabled: !photos.uploading) {
                    let face = Fmt.kopecks(faceValue) ?? 0
                    let bal = Fmt.kopecks(balance) ?? 0
                    let blankCode = code.trimmingCharacters(in: .whitespaces).isEmpty
                    if blankCode && photos.keys.isEmpty {
                        error = "Укажите код или загрузите фото сертификата"
                    } else if store.hasPin && !blankCode && pin.isEmpty {
                        error = "Для \(store.name) нужен PIN"
                    } else if face <= 0 {
                        error = "Укажите номинал"
                    } else if bal <= 0 || bal > face {
                        error = "Остаток должен быть больше нуля и не больше номинала"
                    } else {
                        error = nil
                        onNext()
                    }
                }
            }
        }
    }
}

private struct PriceStep: View {
    @EnvironmentObject var state: AppState
    let store: Store
    let face: Int
    let balance: Int
    @Binding var price: String
    let submit: ((String) -> Void) async -> Void
    @State private var hint: PriceHint? = nil
    @State private var error: String? = nil
    @State private var busy = false
    @State private var showCard = false

    private var priceK: Int { Fmt.kopecks(price) ?? 0 }
    private var rate: Double { (state.me?.commissionDiscounts ?? 0) > 0 ? 0.05 : 0.10 }
    private var commission: Int { Int((Double(priceK) * rate / 100).rounded()) * 100 }

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text("За сколько продаём?").font(Typo.screen)
                    Text("Сертификат \(store.name) · остаток \(Fmt.rub(balance))").font(Typo.secondary).foregroundStyle(Palette.ink600)
                    FieldView(label: "Цена, ₽", text: $price, keyboard: .numberPad)
                        .onChange(of: price) { _, v in
                            let digits = String(v.filter(\.isNumber).prefix(6))
                            if digits != v { price = digits }
                        }
                    HStack(spacing: 8) {
                        ForEach([10, 15, 20], id: \.self) { p in
                            let value = "\(Int((Double(balance) * Double(100 - p) / 100 / 100).rounded()))"
                            ChipView(title: "−\(p)%", selected: price == value) { price = value }
                        }
                    }
                    if let median = hint?.medianDiscountPercent {
                        BannerView(
                            tone: .primary,
                            title: "Похожие продаются со скидкой около \(Int(median.rounded()))%",
                            text: hint?.medianDaysToSell.map { "Обычно уходят за \(max(1, Int($0.rounded()))) дн. · \(hint?.salesCount ?? 0) продаж за 90 дней" },
                            icon: nil
                        )
                    }
                    CardBox {
                        HStack {
                            Text("Цена продажи").font(Typo.secondary).foregroundStyle(Palette.ink600)
                            Spacer()
                            Text(Fmt.rub(priceK)).font(Typo.bodyStrong)
                        }
                        HStack {
                            Text("Комиссия Certify \(Int(rate * 100))%").font(Typo.secondary).foregroundStyle(Palette.ink600)
                            Spacer()
                            Text("−" + Fmt.rub(commission)).font(Typo.bodyStrong)
                        }
                        .padding(.top, 8)
                        Divider().padding(.vertical, 12)
                        HStack {
                            Text("Вы получите").font(Typo.bodyStrong)
                            Spacer()
                            Text(Fmt.rub(priceK - commission)).font(Typo.price).foregroundStyle(Palette.trust)
                        }
                        if let mask = state.me?.payoutCardMask {
                            Text("На карту \(mask)").font(Typo.secondary).foregroundStyle(Palette.ink600).padding(.top, 8)
                        } else {
                            Text("Карта для выплат не привязана — деньги будут ждать, пока вы её не добавите")
                                .font(Typo.secondary).foregroundStyle(Palette.ink600).padding(.vertical, 8)
                            SecondaryButton(title: "Привязать карту") { showCard = true }
                        }
                    }
                    Text("Цена — от 50% до 100% остатка. Деньги придут после того, как покупатель подтвердит код").font(Typo.secondary).foregroundStyle(Palette.ink600)
                    ErrorBanner(message: error)
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 24)
            }
            .scrollDismissesKeyboard(.interactively)
            BottomBar {
                PrimaryButton(title: "Отправить на проверку", loading: busy) {
                    if priceK <= 0 {
                        error = "Укажите цену"
                    } else if priceK > balance {
                        error = "Цена не может быть выше остатка"
                    } else if priceK * 2 < balance {
                        error = "Цена не может быть ниже 50% остатка"
                    } else {
                        error = nil
                        Task {
                            busy = true
                            await submit { error = $0 }
                            busy = false
                        }
                    }
                }
                if face != balance { Text("Номинал \(Fmt.rub(face))").font(Typo.caption).foregroundStyle(Palette.ink500) }
            }
        }
        .task(id: store.id) {
            hint = try? await state.api.priceHint(store.id)
            await state.loadMe()
        }
        .sheet(isPresented: $showCard) { CardBindingView().environmentObject(state) }
    }
}

private struct SellResultView: View {
    @EnvironmentObject var state: AppState
    let result: CreateListingResult
    @State private var listing: Listing? = nil

    var body: some View {
        VStack(spacing: 0) {
            VStack(alignment: .leading, spacing: 16) {
                content
                Spacer()
            }
            .padding(20)
            BottomBar {
                PrimaryButton(title: "Мои объявления") {
                    state.showSell = false
                    state.tab = .deals
                }
                SecondaryButton(title: "В каталог") {
                    state.showSell = false
                    state.tab = .catalog
                }
            }
        }
        .task(id: result.id) {
            for _ in 0..<15 {
                listing = try? await state.api.myListings().items.first { $0.id == result.id }
                if listing?.status != "on_check" || listing?.manualCheck == true { break }
                try? await Task.sleep(nanoseconds: 1_500_000_000)
            }
        }
    }

    @ViewBuilder
    private var content: some View {
        if let l = listing {
            switch l.status {
            case "on_check" where l.manualCheck == true:
                BannerView(tone: .primary, title: "Сертификат на проверке у модератора", text: "Проверка занимает до 24 часов. Мы пришлём уведомление", icon: nil)
            case "on_check":
                checking
            case "active":
                BannerView(tone: .trust, title: "Сертификат в каталоге!", text: "Проверено через магазин. Вы получите \(Fmt.rub(l.payoutAmount)) после продажи")
            case "draft":
                BannerView(tone: .warning, title: "Магазин вернул остаток \(Fmt.rub(l.apiBalance))", text: "Вы указали \(Fmt.rub(l.balance)). Опубликуйте с остатком магазина в разделе «Сделки → Объявления»", icon: nil)
            case "rejected":
                BannerView(tone: .danger, title: "Сертификат не прошёл проверку", text: l.rejectReason, icon: nil)
            default:
                BannerView(tone: .neutral, title: "Статус: \(l.status)", icon: nil)
            }
        } else {
            checking
        }
    }

    private var checking: some View {
        VStack(spacing: 16) {
            BannerView(tone: .primary, title: "Проверяем сертификат через магазин", text: "Обычно это занимает несколько секунд", icon: nil)
            ProgressView()
        }
    }
}
