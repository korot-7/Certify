import SwiftUI

struct DealsView: View {
    @EnvironmentObject var state: AppState
    @State private var tab = 0
    @State private var purchases: [Deal]? = nil
    @State private var sales: [Deal]? = nil
    @State private var listings: [Listing]? = nil
    @State private var error: String? = nil
    @State private var version = 0

    var body: some View {
        VStack(spacing: 0) {
            Text("Сделки").font(Typo.screen).frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 20).padding(.top, 8)
            Picker("", selection: $tab) {
                Text("Покупки").tag(0)
                Text("Продажи").tag(1)
                Text("Объявления").tag(2)
            }
            .pickerStyle(.segmented)
            .padding(20)
            ErrorBanner(message: error).padding(.horizontal, 20)
            ScrollView {
                LazyVStack(spacing: 12) { list }.padding(.horizontal, 20).padding(.bottom, 24)
            }
            .refreshable { await load() }
        }
        .background(Palette.ground)
        .toolbar(.hidden, for: .navigationBar)
        .task(id: "\(tab)-\(version)") { await load() }
    }

    @ViewBuilder
    private var list: some View {
        switch tab {
        case 0, 1:
            let deals = tab == 0 ? purchases : sales
            if let deals {
                if deals.isEmpty {
                    EmptyStateView(
                        title: tab == 0 ? "Покупок пока нет" : "Продаж пока нет",
                        text: tab == 0 ? "Выберите сертификат в каталоге — деньги будут удерживаться до проверки кода" : "Выставите сертификат — кнопка «Продать» внизу"
                    )
                }
                ForEach(deals) { deal in
                    NavigationLink(value: Route.deal(deal.id)) { DealRow(deal: deal) }.buttonStyle(.plain)
                }
            } else {
                ProgressView().padding(40)
            }
        default:
            if let listings {
                if listings.isEmpty {
                    EmptyStateView(title: "Объявлений нет", text: "Нажмите «Продать», чтобы выставить сертификат")
                }
                ForEach(listings) { l in
                    MyListingCard(listing: l) { version += 1 }
                }
            } else {
                ProgressView().padding(40)
            }
        }
    }

    private func load() async {
        do {
            switch tab {
            case 0: purchases = try await state.api.myDeals(role: "buyer").items
            case 1: sales = try await state.api.myDeals(role: "seller").items
            default: listings = try await state.api.myListings().items
            }
            error = nil
        } catch {
            self.error = error.localizedDescription
        }
    }
}

struct DealRow: View {
    let deal: Deal

    var body: some View {
        CardBox {
            HStack(spacing: 12) {
                StoreTile(store: deal.listing.store, size: 44)
                VStack(alignment: .leading, spacing: 2) {
                    Text("№ \(deal.number) · \(deal.listing.store.name)").font(Typo.bodyStrong).foregroundStyle(Palette.ink900)
                    Text("\(Fmt.rub(deal.amount)) · \(Fmt.dateTime(deal.createdAt))").font(Typo.secondary).foregroundStyle(Palette.ink600)
                }
                Spacer()
            }
            HStack(spacing: 6) {
                StatusBadge(map: Labels.dealStatus, status: deal.status)
                if deal.status == "disputed", let ds = deal.disputeStatus { StatusBadge(map: Labels.disputeStatus, status: ds) }
            }
            .padding(.top, 10)
        }
    }
}

struct MyListingCard: View {
    @EnvironmentObject var state: AppState
    let listing: Listing
    let onChanged: () -> Void
    @State private var editing = false
    @State private var price = ""
    @State private var error: String? = nil

    var body: some View {
        CardBox {
            HStack(spacing: 12) {
                StoreTile(store: listing.store, size: 44)
                VStack(alignment: .leading, spacing: 2) {
                    Text(listing.store.name).font(Typo.bodyStrong)
                    Text("Остаток \(Fmt.rub(listing.balance)) · до \(Fmt.date(listing.expiresOn))").font(Typo.secondary).foregroundStyle(Palette.ink600)
                }
                Spacer()
                Text(Fmt.rub(listing.price)).font(.custom("Manrope", size: 18).weight(.heavy))
            }
            HStack {
                StatusBadge(map: Labels.listingStatus, status: listing.status)
                Spacer()
                if listing.status == "active" { Text("\(listing.viewsCount ?? 0) просмотров").font(Typo.secondary).foregroundStyle(Palette.ink600) }
            }
            .padding(.top, 10)
            VStack(alignment: .leading, spacing: 8) {
                if let payout = listing.payoutAmount {
                    Text("Вы получите \(Fmt.rub(payout)) после продажи").font(Typo.secondary).foregroundStyle(Palette.trust)
                }
                if listing.status == "rejected", let reason = listing.rejectReason {
                    BannerView(tone: .danger, title: "Не прошёл проверку", text: reason, icon: nil)
                }
                if listing.status == "on_check" {
                    Text(listing.manualCheck == true ? "Проверяет модератор — обычно до 24 часов" : "Проверяем через API магазина — несколько секунд")
                        .font(Typo.secondary).foregroundStyle(Palette.ink600)
                }
                if listing.status == "draft", let apiBalance = listing.apiBalance {
                    BannerView(tone: .warning, title: "Магазин вернул другой остаток: \(Fmt.rub(apiBalance))", text: "Опубликуйте с этим остатком или снимите объявление", icon: nil)
                    let newPrice = listing.price * apiBalance / max(listing.balance, 1) / 100 * 100
                    PrimaryButton(title: "Опубликовать за \(Fmt.rub(newPrice))") { act { _ = try await state.api.acceptBalance(listing.id, price: newPrice) } }
                }
                if listing.status == "active" || listing.status == "draft" {
                    if editing {
                        FieldView(label: "Новая цена, ₽", text: $price, keyboard: .numberPad)
                        PrimaryButton(title: "Сохранить цену") {
                            act {
                                _ = try await state.api.changePrice(listing.id, price: Fmt.kopecks(price) ?? 0)
                                editing = false
                            }
                        }
                    } else {
                        HStack(spacing: 8) {
                            if listing.status == "active" {
                                SecondaryButton(title: "Изменить цену") {
                                    price = "\(listing.price / 100)"
                                    editing = true
                                }
                            }
                            SecondaryButton(title: "Снять", color: Palette.danger) { act { _ = try await state.api.withdraw(listing.id) } }
                        }
                    }
                }
                ErrorBanner(message: error)
            }
            .padding(.top, 8)
        }
    }

    private func act(_ work: @escaping () async throws -> Void) {
        Task {
            do {
                try await work()
                error = nil
                onChanged()
            } catch {
                self.error = error.localizedDescription
            }
        }
    }
}

struct DealView: View {
    @EnvironmentObject var state: AppState
    let id: String
    @State private var deal: Deal? = nil
    @State private var code: CodeView? = nil
    @State private var error: String? = nil
    @State private var busy = false
    @State private var confirmAsk = false
    @State private var paying = false
    @State private var captured = UIScreen.main.isCaptured

    var body: some View {
        Group {
            if let d = deal {
                VStack(spacing: 0) {
                    ScrollView {
                        TimelineView(.periodic(from: .now, by: 1)) { context in
                            VStack(alignment: .leading, spacing: 16) {
                                header(d)
                                if d.role == "buyer" { buyerSection(d, now: context.date) } else { sellerSection(d) }
                                facts(d)
                                ErrorBanner(message: error)
                            }
                            .padding(20)
                        }
                    }
                    actions(d)
                }
            } else if let error {
                VStack { ErrorBanner(message: error); Spacer() }.padding(20)
            } else {
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .background(Palette.ground)
        .screenTitle(deal.map { "Сделка № \($0.number)" } ?? "Сделка")
        .toolbar {
            if let d = deal {
                ToolbarItem(placement: .topBarTrailing) { StatusBadge(map: Labels.dealStatus, status: d.status) }
            }
        }
        .task(id: id) { await load() }
        .refreshable { await load() }
        .onReceive(NotificationCenter.default.publisher(for: UIScreen.capturedDidChangeNotification)) { _ in
            captured = UIScreen.main.isCaptured
        }
        .alert("Код сработал?", isPresented: $confirmAsk) {
            Button("Отмена", role: .cancel) {}
            Button("Да, подтверждаю") {
                Task {
                    busy = true
                    defer { busy = false }
                    do { deal = try await state.api.confirm(id) } catch { self.error = error.localizedDescription }
                }
            }
        } message: {
            Text("Продавец сразу получит деньги. Открыть спор после подтверждения будет нельзя.")
        }
        .fullScreenCover(isPresented: $paying) {
            PaymentView(dealId: id) {
                paying = false
                Task { await load() }
            }
            .environmentObject(state)
        }
    }

    private func load() async {
        do {
            let d = try await state.api.deal(id)
            deal = d
            if d.role == "buyer", ["paid", "disputed", "completed"].contains(d.status) {
                code = try await state.api.code(id)
            }
        } catch {
            self.error = error.localizedDescription
        }
    }

    private func header(_ d: Deal) -> some View {
        HStack(spacing: 12) {
            StoreTile(store: d.listing.store, size: 48)
            VStack(alignment: .leading, spacing: 2) {
                Text(d.listing.store.name).font(Typo.subtitle)
                Text("Номинал \(Fmt.rub(d.listing.faceValue)) · остаток \(Fmt.rub(d.listing.balance))").font(Typo.secondary).foregroundStyle(Palette.ink600)
            }
        }
    }

    @ViewBuilder
    private func buyerSection(_ d: Deal, now: Date) -> some View {
        switch d.status {
        case "reserved":
            let left = Fmt.remaining(d.reservedUntil, now: now).map(Fmt.timer) ?? "—"
            BannerView(tone: .primary, title: "Сертификат забронирован за вами", text: "Оплатите \(Fmt.rub(d.amount)) за \(left) — иначе бронь снимется", icon: "lock")
            if d.payment?.status == "failed" {
                BannerView(tone: .danger, title: "Банк отклонил оплату", text: "Попробуйте ещё раз или другой картой", icon: nil)
            }
            NumberedSteps(steps: Labels.safeDealSteps)
        case "paid":
            BannerView(
                tone: .trust,
                title: "\(Fmt.rub(d.amount)) удерживаются до проверки",
                text: "Продавец получит деньги, когда вы подтвердите код",
                trailing: Fmt.remaining(d.confirmDeadline, now: now).map(Fmt.timer)
            )
            codeBlock
            CardBox {
                Text("Что сделать сейчас").font(Typo.subtitle).padding(.bottom, 12)
                NumberedSteps(steps: [
                    "Проверьте баланс на сайте или в магазине \(d.listing.store.name)",
                    "Если всё в порядке — нажмите «Код сработал»",
                    "Если код не принимают — откройте спор, мы вернём деньги после проверки",
                ])
                Text("Без ответа через 72 часа сделка завершится автоматически").font(Typo.secondary).foregroundStyle(Palette.ink600).padding(.top, 8)
            }
        case "disputed":
            codeBlock
            BannerView(tone: .danger, title: "Открыт спор", text: "Деньги заморожены до решения модератора", icon: nil)
            if let disputeId = d.disputeId {
                NavigationLink(value: Route.dispute(disputeId)) { outlineLabel("Открыть спор") }
            }
        case "completed":
            codeBlock
            BannerView(tone: .trust, title: "Сделка завершена", text: d.completionType == "auto" ? "Завершена автоматически по истечении 72 часов" : "Спасибо за покупку!")
            if let disputeId = d.disputeId {
                NavigationLink(value: Route.dispute(disputeId)) { outlineLabel("История спора") }
            }
        case "refunded":
            BannerView(tone: .warning, title: "Деньги возвращены", text: "Возврат на карту обычно занимает до 3 рабочих дней", icon: nil)
            if let disputeId = d.disputeId {
                NavigationLink(value: Route.dispute(disputeId)) { outlineLabel("История спора") }
            }
        default:
            BannerView(tone: .neutral, title: "Бронь снята", text: "Сертификат вернулся в каталог", icon: nil)
        }
    }

    @ViewBuilder
    private func sellerSection(_ d: Deal) -> some View {
        switch d.status {
        case "reserved":
            BannerView(tone: .neutral, title: "Покупатель оплачивает", text: "Бронь до \(Fmt.dateTime(d.reservedUntil))", icon: nil)
        case "paid":
            BannerView(tone: .trust, title: "Оплата получена и удерживается", text: "Покупатель проверяет код до \(Fmt.dateTime(d.confirmDeadline)). После подтверждения вы получите \(Fmt.rub(d.payoutAmount))")
        case "disputed":
            BannerView(tone: .danger, title: "Покупатель открыл спор", text: "Ответьте с доказательствами, иначе спор будет решён без вас", icon: nil)
        case "completed":
            BannerView(tone: .trust, title: "Сделка завершена", text: "Выплата \(Fmt.rub(d.payoutAmount)): \(Labels.payoutStatus[d.payoutStatus ?? ""] ?? "готовится")")
        case "refunded":
            BannerView(tone: .warning, title: "Деньги возвращены покупателю", text: "По решению спора", icon: nil)
        default:
            BannerView(tone: .neutral, title: "Бронь отменена", text: "Сертификат снова в каталоге", icon: nil)
        }
        if let disputeId = d.disputeId {
            NavigationLink(value: Route.dispute(disputeId)) { outlineLabel(d.status == "disputed" ? "Ответить в споре" : "История спора") }
        }
    }

    private func outlineLabel(_ title: String) -> some View {
        Text(title)
            .font(Typo.button)
            .frame(maxWidth: .infinity, minHeight: 52)
            .foregroundStyle(Palette.primary)
            .overlay(RoundedRectangle(cornerRadius: 12).stroke(Palette.primary, lineWidth: 1.5))
    }

    @ViewBuilder
    private var codeBlock: some View {
        if let code {
            CardBox {
                Text("КОД СЕРТИФИКАТА").font(Typo.caption).foregroundStyle(Palette.ink500).padding(.bottom, 8)
                if captured {
                    BannerView(tone: .warning, title: "Код скрыт", text: "Идёт запись или трансляция экрана", icon: "eye.slash")
                } else {
                    if let value = code.code {
                        HStack {
                            Text(value).font(.system(size: 18, weight: .bold, design: .monospaced)).foregroundStyle(Palette.ink900).textSelection(.enabled)
                            Spacer()
                            Button { UIPasteboard.general.string = value } label: { Image(systemName: "doc.on.doc").foregroundStyle(Palette.primary) }
                        }
                        .padding(.horizontal, 16)
                        .padding(.vertical, 14)
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(Palette.primary, style: StrokeStyle(lineWidth: 1.5, dash: [7, 5])))
                    }
                    if let pin = code.pin {
                        HStack {
                            Text("PIN").font(Typo.secondary).foregroundStyle(Palette.ink600)
                            Spacer()
                            Text(pin).font(.system(size: 18, weight: .bold, design: .monospaced))
                        }
                        .padding(.top, 8)
                    }
                    if let file = code.fileUrl, let url = URL(string: file) {
                        Link("Открыть файл сертификата", destination: url).font(Typo.bodyStrong).padding(.top, 8)
                    }
                }
            }
        }
    }

    private func facts(_ d: Deal) -> some View {
        CardBox {
            FactRow(label: "Сумма", value: Fmt.rub(d.amount))
            if d.role == "seller" {
                FactRow(label: "Комиссия сервиса", value: Fmt.rub(d.commission))
                FactRow(label: "Вам к выплате", value: Fmt.rub(d.payoutAmount))
            }
            FactRow(label: d.role == "buyer" ? "Продавец" : "Покупатель", value: d.counterparty?.displayName ?? "—")
            FactRow(label: "Создана", value: Fmt.dateTime(d.createdAt))
            if d.codeRevealedAt != nil { FactRow(label: "Код выдан", value: Fmt.dateTime(d.codeRevealedAt)) }
            if d.completedAt != nil { FactRow(label: "Завершена", value: Fmt.dateTime(d.completedAt)) }
        }
    }

    @ViewBuilder
    private func actions(_ d: Deal) -> some View {
        if d.role == "buyer" && d.status == "reserved" {
            BottomBar {
                PrimaryButton(title: "Оплатить \(Fmt.rub(d.amount))") { paying = true }
                SecondaryButton(title: "Отменить бронь", color: Palette.danger) {
                    Task {
                        do { deal = try await state.api.cancel(d.id) } catch { self.error = error.localizedDescription }
                    }
                }
            }
        } else if d.role == "buyer" && d.status == "paid" {
            BottomBar {
                PrimaryButton(title: "Код сработал", color: Palette.trust, loading: busy) { confirmAsk = true }
                NavigationLink(value: Route.openDispute(d.id)) {
                    Text("Код не сработал — открыть спор")
                        .font(Typo.button)
                        .frame(maxWidth: .infinity, minHeight: 52)
                        .foregroundStyle(Palette.danger)
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(Palette.danger, lineWidth: 1.5))
                }
            }
        } else if d.canReview && !d.reviewLeft && ["completed", "refunded"].contains(d.status) {
            BottomBar {
                NavigationLink(value: Route.review(d.id)) {
                    Text("Оставить отзыв")
                        .font(Typo.button)
                        .frame(maxWidth: .infinity, minHeight: 52)
                        .foregroundStyle(.white)
                        .background(Palette.primary, in: RoundedRectangle(cornerRadius: 12))
                }
            }
        }
    }
}

struct OpenDisputeView: View {
    @EnvironmentObject var state: AppState
    let dealId: String
    @State private var reason = "redeemed"
    @State private var comment = ""
    @StateObject private var photos = PhotoUploads()
    @State private var error: String? = nil
    @State private var busy = false
    @State private var openedId: String? = nil

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    BannerView(tone: .primary, title: "Деньги остаются замороженными", text: "Мы запросим магазин и рассмотрим спор. Продавцу даётся 48 часов на ответ.")
                    Text("Что случилось?").font(Typo.subtitle)
                    VStack(alignment: .leading, spacing: 8) {
                        ForEach(Labels.disputeReasons, id: \.0) { key, label in
                            ChipView(title: label, selected: reason == key) { reason = key }
                        }
                    }
                    FieldView(label: "Опишите ситуацию", text: $comment, placeholder: "Например: на кассе сказали, что код уже использован", multiline: true)
                    PhotoAttachments(uploads: photos, purpose: "dispute")
                    ErrorBanner(message: error)
                }
                .padding(20)
            }
            BottomBar {
                PrimaryButton(title: "Открыть спор", color: Palette.danger, loading: busy, enabled: !comment.trimmingCharacters(in: .whitespaces).isEmpty && !photos.uploading) {
                    Task {
                        busy = true
                        defer { busy = false }
                        do {
                            let dispute = try await state.api.openDispute(dealId: dealId, reason: reason, comment: comment, attachments: photos.keys)
                            openedId = dispute.id
                        } catch {
                            self.error = error.localizedDescription
                        }
                    }
                }
            }
        }
        .background(Palette.ground)
        .screenTitle("Открыть спор")
        .navigationDestination(item: $openedId) { DisputeView(id: $0) }
    }
}

struct DisputeView: View {
    @EnvironmentObject var state: AppState
    let id: String
    @State private var dispute: Dispute? = nil
    @State private var text = ""
    @StateObject private var photos = PhotoUploads()
    @State private var error: String? = nil

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    if let d = dispute {
                        HStack {
                            StatusBadge(map: Labels.disputeStatus, status: d.status)
                            Text(Labels.disputeReason(d.reason)).font(Typo.secondary).foregroundStyle(Palette.ink600)
                        }
                        if d.status == "resolved" {
                            BannerView(
                                tone: .trust,
                                title: Labels.resolutions[d.resolution ?? ""] ?? "Спор решён",
                                text: [d.refundAmount.map { "Возврат \(Fmt.rub($0))" }, d.resolutionText].compactMap { $0 }.joined(separator: " · ")
                            )
                        } else if d.status == "waiting_seller" {
                            BannerView(tone: .warning, title: "Ждём ответа продавца", text: "до \(Fmt.dateTime(d.sellerDeadline))", icon: nil)
                        }
                        if let hint = d.storeCheckResult?.hintText {
                            BannerView(tone: .primary, title: "Ответ магазина", text: hint, icon: nil)
                        }
                        ForEach(d.messages) { m in message(m) }
                    } else if error == nil {
                        ProgressView().frame(maxWidth: .infinity)
                    }
                    ErrorBanner(message: error)
                }
                .padding(20)
            }
            if let d = dispute, d.status != "resolved" {
                BottomBar {
                    FieldView(label: "Сообщение", text: $text, multiline: true)
                    PhotoAttachments(uploads: photos, purpose: "dispute")
                    PrimaryButton(title: "Отправить", enabled: !text.trimmingCharacters(in: .whitespaces).isEmpty && !photos.uploading) {
                        Task {
                            do {
                                try await state.api.sendDisputeMessage(d.id, text: text, attachments: photos.keys)
                                text = ""
                                photos.clear()
                                await load()
                            } catch {
                                self.error = error.localizedDescription
                            }
                        }
                    }
                }
            }
        }
        .background(Palette.ground)
        .screenTitle(dispute.map { "Спор по сделке № \($0.dealNumber)" } ?? "Спор")
        .task(id: id) { await load() }
    }

    private func load() async {
        do { dispute = try await state.api.dispute(id) } catch { self.error = error.localizedDescription }
    }

    private func message(_ m: DisputeMessage) -> some View {
        let background: Color = m.authorRole == "buyer" ? Palette.primary50 : (m.authorRole == "seller" ? Palette.warning50 : Palette.trust50)
        let alignment: Alignment = m.authorRole == "buyer" ? .leading : (m.authorRole == "seller" ? .trailing : .center)
        return VStack(alignment: .leading, spacing: 4) {
            Text("\(m.authorName) · \(Fmt.dateTime(m.createdAt))").font(Typo.caption).foregroundStyle(Palette.ink500)
            Text(m.text).font(Typo.body).foregroundStyle(Palette.ink900)
            ForEach(Array(m.attachments.enumerated()), id: \.offset) { index, url in
                if let link = URL(string: url) { Link("Вложение \(index + 1)", destination: link).font(Typo.bodyStrong) }
            }
        }
        .padding(12)
        .frame(maxWidth: 300, alignment: .leading)
        .background(background, in: RoundedRectangle(cornerRadius: 12))
        .frame(maxWidth: .infinity, alignment: alignment)
    }
}

struct ReviewView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    let dealId: String
    @State private var score = 5
    @State private var text = ""
    @State private var error: String? = nil

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text("Как прошла сделка?").font(Typo.subtitle)
                HStack(spacing: 8) {
                    ForEach(1...5, id: \.self) { i in
                        Button { score = i } label: {
                            Image(systemName: i <= score ? "star.fill" : "star").font(.system(size: 32)).foregroundStyle(Palette.warning)
                        }
                    }
                }
                FieldView(label: "Комментарий", text: $text, multiline: true)
                Text("Не указывайте телефоны и ссылки — такие отзывы уходят на модерацию").font(Typo.secondary).foregroundStyle(Palette.ink600)
                ErrorBanner(message: error)
                PrimaryButton(title: "Отправить отзыв") {
                    Task {
                        do {
                            try await state.api.review(dealId: dealId, score: score, text: text)
                            dismiss()
                        } catch let e as APIError where e.status == 409 {
                            error = "Вы уже оставили отзыв"
                        } catch {
                            self.error = error.localizedDescription
                        }
                    }
                }
            }
            .padding(20)
        }
        .background(Palette.ground)
        .screenTitle("Отзыв")
    }
}
