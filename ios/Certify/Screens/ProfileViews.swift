import SwiftUI

struct NotificationsView: View {
    @EnvironmentObject var state: AppState
    @State private var items: [AppNotification]? = nil
    @State private var error: String? = nil

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Text("Уведомления").font(Typo.screen)
                Spacer()
                Button("Прочитать все") {
                    Task {
                        try? await state.api.readAll()
                        await load()
                    }
                }
                .font(Typo.secondary.weight(.semibold))
            }
            .padding(.horizontal, 20)
            .padding(.top, 8)
            .padding(.bottom, 12)
            ErrorBanner(message: error).padding(.horizontal, 20)
            ScrollView {
                LazyVStack(spacing: 8) {
                    if let items {
                        if items.isEmpty { EmptyStateView(title: "Пока тихо", text: "Здесь появятся новости о ваших сделках и объявлениях") }
                        ForEach(items) { n in
                            Button { open(n) } label: { row(n) }.buttonStyle(.plain)
                        }
                    } else {
                        ProgressView().padding(40)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 24)
            }
            .refreshable { await load() }
        }
        .background(Palette.ground)
        .toolbar(.hidden, for: .navigationBar)
        .task { await load() }
    }

    private func row(_ n: AppNotification) -> some View {
        CardBox(padding: 14) {
            HStack(alignment: .top, spacing: 10) {
                Circle().fill(n.readAt == nil ? Palette.primary : .clear).frame(width: 8, height: 8).padding(.top, 6)
                VStack(alignment: .leading, spacing: 4) {
                    Text(n.title).font(Typo.bodyStrong).foregroundStyle(Palette.ink900)
                    Text(n.body).font(Typo.secondary).foregroundStyle(Palette.ink600)
                    Text(Fmt.dateTime(n.createdAt)).font(Typo.caption).foregroundStyle(Palette.ink500)
                }
                Spacer(minLength: 0)
            }
        }
    }

    private func open(_ n: AppNotification) {
        Task {
            if n.readAt == nil { try? await state.api.read(n.id) }
            await state.loadMe()
            await load()
        }
        if let id = n.payload["dispute_id"]?.stringValue {
            state.open(.dispute(id))
        } else if let id = n.payload["deal_id"]?.stringValue {
            state.open(.deal(id))
        } else if n.payload["listing_id"] != nil {
            state.tab = .deals
        }
    }

    private func load() async {
        do {
            items = try await state.api.notifications().items
            error = nil
        } catch {
            self.error = error.localizedDescription
        }
    }
}

struct ProfileView: View {
    @EnvironmentObject var state: AppState
    @State private var editingName = false
    @State private var name = ""
    @State private var error: String? = nil

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text("Профиль").font(Typo.screen)
                if let me = state.me {
                    CardBox {
                        HStack(spacing: 14) {
                            AvatarView(name: me.displayName, size: 56)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(me.displayName).font(Typo.subtitle)
                                Text(me.email).font(Typo.secondary).foregroundStyle(Palette.ink600)
                            }
                            Spacer()
                            Button { name = me.displayName; editingName = true } label: { Image(systemName: "pencil") }
                        }
                        HStack(spacing: 8) {
                            StatBox(label: "РЕЙТИНГ", value: Fmt.rating(me.rating))
                            StatBox(label: "СДЕЛОК", value: "\(me.dealsCount)")
                            StatBox(label: "ОТЗЫВОВ", value: "\(me.reviewsCount)")
                        }
                        .padding(.top, 12)
                    }
                    if !me.phoneVerified {
                        NavigationLink(value: Route.phone) {
                            BannerView(tone: .warning, title: "Подтвердите телефон", text: "Без этого нельзя покупать и продавать", icon: "phone")
                        }
                        .buttonStyle(.plain)
                    }
                    if me.commissionDiscounts > 0 {
                        BannerView(tone: .trust, title: "Комиссия 5% на \(me.commissionDiscounts) \(Fmt.plural(me.commissionDiscounts, "продажу", "продажи", "продаж"))", text: "Бонус за приглашённых друзей", icon: "gift")
                    }
                    CardBox(padding: 0) {
                        menuLink("Выплаты и карта", me.payoutCardMask ?? "Не привязана", "creditcard", .payouts)
                        Divider().padding(.leading, 52)
                        menuLink("Пригласить друга", "Комиссия 5% за каждого", "person.2", .referral)
                        Divider().padding(.leading, 52)
                        menuLink("Телефон", me.phone ?? "Не указан", "phone", .phone)
                        Divider().padding(.leading, 52)
                        menuLink("Активные сеансы", "Устройства с доступом", "iphone", .sessions)
                        Divider().padding(.leading, 52)
                        menuLink("Адрес сервера", state.api.baseURL, "server.rack", .server)
                    }
                    CardBox {
                        Text("Уведомления").font(Typo.subtitle).padding(.bottom, 8)
                        Toggle("Push-уведомления", isOn: Binding(get: { me.notifyPush }, set: { v in update(["notify_push": v]) }))
                        Toggle("Письма на e-mail", isOn: Binding(get: { me.notifyEmail }, set: { v in update(["notify_email": v]) }))
                    }
                    .tint(Palette.primary)
                    .font(Typo.body)
                    ErrorBanner(message: error)
                    SecondaryButton(title: "Выйти", color: Palette.danger) { Task { await state.logout() } }
                }
            }
            .padding(20)
        }
        .background(Palette.ground)
        .toolbar(.hidden, for: .navigationBar)
        .refreshable { await state.loadMe() }
        .task { await state.loadMe() }
        .alert("Имя в профиле", isPresented: $editingName) {
            TextField("Имя", text: $name)
            Button("Отмена", role: .cancel) {}
            Button("Сохранить") { update(["display_name": name]) }
        }
    }

    private func menuLink(_ title: String, _ subtitle: String, _ icon: String, _ route: Route) -> some View {
        NavigationLink(value: route) {
            HStack(spacing: 14) {
                Image(systemName: icon).frame(width: 24).foregroundStyle(Palette.primary)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(Typo.bodyStrong).foregroundStyle(Palette.ink900)
                    Text(subtitle).font(Typo.secondary).foregroundStyle(Palette.ink600).lineLimit(1)
                }
                Spacer()
                Image(systemName: "chevron.right").foregroundStyle(Palette.ink500)
            }
            .padding(14)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func update(_ fields: [String: Any]) {
        Task {
            do {
                state.me = try await state.api.updateMe(fields)
                error = nil
            } catch {
                self.error = error.localizedDescription
            }
        }
    }
}

struct PayoutsView: View {
    @EnvironmentObject var state: AppState
    @State private var methods: [PayoutMethod] = []
    @State private var payouts: [Payout]? = nil
    @State private var error: String? = nil
    @State private var showCard = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text("Карта для выплат").font(Typo.subtitle)
                if methods.isEmpty {
                    BannerView(tone: .warning, title: "Карта не привязана", text: "Деньги за продажи будут ждать, пока вы её не добавите", icon: "creditcard")
                }
                ForEach(methods) { m in
                    CardBox {
                        HStack {
                            Image(systemName: "creditcard.fill").foregroundStyle(Palette.primary)
                            Text(m.cardMask).font(Typo.bodyStrong)
                            if m.isDefault { BadgeView(text: "Основная", tone: .trust) }
                            Spacer()
                            Button("Отвязать", role: .destructive) {
                                Task {
                                    do {
                                        try await state.api.unbindCard(m.id)
                                        await load()
                                    } catch {
                                        self.error = error.localizedDescription
                                    }
                                }
                            }
                            .font(Typo.secondary.weight(.semibold))
                        }
                    }
                }
                SecondaryButton(title: methods.isEmpty ? "Привязать карту" : "Заменить карту") { showCard = true }
                Text("Карта вводится на защищённой странице платёжного провайдера — Certify не видит её номер").font(Typo.secondary).foregroundStyle(Palette.ink600)
                ErrorBanner(message: error)
                Text("История выплат").font(Typo.subtitle).padding(.top, 8)
                if let payouts {
                    if payouts.isEmpty { EmptyStateView(title: "Выплат пока нет", text: "Они появятся после первой продажи") }
                    ForEach(payouts) { p in
                        CardBox {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(p.dealNumber.map { "Сделка № \($0)" } ?? "Выплата").font(Typo.bodyStrong)
                                    Text("\(Fmt.dateTime(p.createdAt)) · \(p.cardMask ?? "")").font(Typo.secondary).foregroundStyle(Palette.ink600)
                                }
                                Spacer()
                                Text(Fmt.rub(p.amount)).font(Typo.bodyStrong)
                            }
                            HStack {
                                BadgeView(text: Labels.payoutStatus[p.status] ?? p.status, tone: p.status == "succeeded" ? .trust : (p.status == "failed" ? .danger : .neutral))
                                if let err = p.lastError, p.status == "failed" { Text(err).font(Typo.caption).foregroundStyle(Palette.danger) }
                            }
                            .padding(.top, 8)
                        }
                    }
                } else {
                    ProgressView().frame(maxWidth: .infinity)
                }
            }
            .padding(20)
        }
        .background(Palette.ground)
        .screenTitle("Выплаты")
        .task { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $showCard, onDismiss: { Task { await load() } }) { CardBindingView().environmentObject(state) }
    }

    private func load() async {
        do {
            methods = try await state.api.payoutMethods()
            payouts = try await state.api.payouts().items
            await state.loadMe()
            error = nil
        } catch {
            self.error = error.localizedDescription
        }
    }
}

struct ReferralView: View {
    @EnvironmentObject var state: AppState
    @State private var referral: Referral? = nil
    @State private var error: String? = nil
    @State private var copied = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                BannerView(tone: .primary, title: "Приглашайте друзей", text: "Когда друг завершит первую сделку, вы получите сниженную комиссию 5% на следующую продажу", icon: "gift")
                ErrorBanner(message: error)
                if let r = referral {
                    CardBox {
                        Text("ВАШ КОД").font(Typo.caption).foregroundStyle(Palette.ink500)
                        Text(r.code).font(Typo.display).foregroundStyle(Palette.primary).padding(.vertical, 4)
                        Text(r.link).font(Typo.secondary).foregroundStyle(Palette.ink600).textSelection(.enabled)
                        HStack(spacing: 8) {
                            SecondaryButton(title: copied ? "Скопировано" : "Копировать") {
                                UIPasteboard.general.string = r.link
                                copied = true
                            }
                            ShareLink(item: r.link) {
                                Text("Поделиться")
                                    .font(Typo.button)
                                    .frame(maxWidth: .infinity, minHeight: 52)
                                    .foregroundStyle(.white)
                                    .background(Palette.primary, in: RoundedRectangle(cornerRadius: 12))
                            }
                        }
                        .padding(.top, 12)
                    }
                    HStack(spacing: 8) {
                        StatBox(label: "ПРИГЛАШЕНО", value: "\(r.invitedCount)")
                        StatBox(label: "С БОНУСОМ", value: "\(r.rewardedCount)")
                        StatBox(label: "ДОСТУПНО", value: "\(r.rewardsAvailable)")
                    }
                } else if error == nil {
                    ProgressView().frame(maxWidth: .infinity)
                }
            }
            .padding(20)
        }
        .background(Palette.ground)
        .screenTitle("Пригласить друга")
        .task {
            do { referral = try await state.api.referral() } catch { self.error = error.localizedDescription }
        }
    }
}

struct SessionsView: View {
    @EnvironmentObject var state: AppState
    @State private var sessions: [SessionInfo]? = nil
    @State private var error: String? = nil

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                ErrorBanner(message: error)
                if let sessions {
                    ForEach(sessions) { s in
                        CardBox {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(s.deviceName ?? "Неизвестное устройство").font(Typo.bodyStrong)
                                    Text("\(s.ip ?? "—") · вход \(Fmt.dateTime(s.createdAt))").font(Typo.secondary).foregroundStyle(Palette.ink600)
                                }
                                Spacer()
                                if s.current { BadgeView(text: "Это устройство", tone: .trust) }
                            }
                        }
                    }
                } else if error == nil {
                    ProgressView().frame(maxWidth: .infinity)
                }
                SecondaryButton(title: "Выйти на всех устройствах", color: Palette.danger) {
                    Task { await state.logout(all: true) }
                }
                .padding(.top, 8)
            }
            .padding(20)
        }
        .background(Palette.ground)
        .screenTitle("Активные сеансы")
        .task {
            do { sessions = try await state.api.sessions() } catch { self.error = error.localizedDescription }
        }
    }
}
