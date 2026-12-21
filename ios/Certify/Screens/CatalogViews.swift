import SwiftUI

struct ListingCardView: View {
    let listing: Listing

    var body: some View {
        CardBox {
            HStack(alignment: .top, spacing: 14) {
                StoreTile(store: listing.store)
                VStack(alignment: .leading, spacing: 2) {
                    Text(listing.store.name).font(Typo.subtitle).foregroundStyle(Palette.ink900).lineLimit(1)
                    Text("\(Labels.category(listing.store.category)) · до \(Fmt.date(listing.expiresOn))")
                        .font(Typo.secondary).foregroundStyle(Palette.ink600)
                }
                Spacer(minLength: 0)
                BadgeView(text: "−\(listing.discountPercent)%", tone: .primary)
            }
            HStack(alignment: .bottom) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Номинал \(Fmt.rub(listing.faceValue))" + (listing.balance != listing.faceValue ? " · остаток \(Fmt.rub(listing.balance))" : ""))
                        .font(Typo.secondary).foregroundStyle(Palette.ink600)
                    Text(Fmt.rub(listing.price)).font(Typo.price).foregroundStyle(Palette.ink900)
                }
                Spacer(minLength: 8)
                ExpiryBadge(listing: listing)
            }
            .padding(.top, 12)
        }
    }
}

struct ExpiryBadge: View {
    let listing: Listing

    var body: some View {
        if listing.daysToExpiry <= 14 {
            let d = listing.daysToExpiry
            BadgeView(text: "Сгорает через \(d) \(Fmt.plural(d, "день", "дня", "дней"))", tone: .warning)
        } else {
            BadgeView(text: "Проверено", tone: .trust)
        }
    }
}

struct CatalogView: View {
    @EnvironmentObject var state: AppState
    @State private var query = ""
    @State private var category = ""
    @State private var sort = "discount"
    @State private var minDiscount: Double = 0
    @State private var faceMin = ""
    @State private var faceMax = ""
    @State private var showFilters = false
    @State private var items: [Listing] = []
    @State private var total = 0
    @State private var cursor: String? = nil
    @State private var loading = true
    @State private var error: String? = nil
    @State private var version = 0

    private var loadKey: String { "\(query)|\(category)|\(sort)|\(version)" }

    private var sortLabel: String { Labels.sorts.first(where: { $0.0 == sort })?.1 ?? "" }

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Text("Каталог").font(Typo.screen).foregroundStyle(Palette.ink900)
                Spacer()
                Button { showFilters = true } label: {
                    Image(systemName: "slider.horizontal.3")
                        .foregroundStyle(Palette.ink900)
                        .frame(width: 44, height: 44)
                        .background(Color.white, in: RoundedRectangle(cornerRadius: 12))
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(Palette.line))
                }
            }
            .padding(.horizontal, 20)
            .padding(.top, 8)
            HStack(spacing: 10) {
                Image(systemName: "magnifyingglass").foregroundStyle(Palette.ink500)
                TextField("Магазин, например, М.Видео", text: $query).font(Typo.body).autocorrectionDisabled()
            }
            .padding(.horizontal, 16)
            .frame(height: 52)
            .background(Palette.field, in: RoundedRectangle(cornerRadius: 12))
            .padding(.horizontal, 20)
            .padding(.top, 12)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ChipView(title: "Все", selected: category.isEmpty) { category = "" }
                    ForEach(Labels.categories, id: \.0) { key, label in
                        ChipView(title: label, selected: category == key) { category = key }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 12)
            }
            Text("\(total) \(Fmt.plural(total, "проверенный сертификат", "проверенных сертификата", "проверенных сертификатов")) · \(sortLabel)")
                .font(Typo.secondary).foregroundStyle(Palette.ink600)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 20)
                .padding(.bottom, 8)
            content
        }
        .background(Palette.ground)
        .toolbar(.hidden, for: .navigationBar)
        .task(id: loadKey) {
            try? await Task.sleep(nanoseconds: 300_000_000)
            if Task.isCancelled { return }
            await load(more: false)
        }
        .sheet(isPresented: $showFilters) { filters.presentationDetents([.medium, .large]) }
    }

    @ViewBuilder
    private var content: some View {
        if loading && items.isEmpty {
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if let error, items.isEmpty {
            VStack(spacing: 12) {
                ErrorBanner(message: error)
                SecondaryButton(title: "Повторить") { version += 1 }
            }
            .padding(20)
            Spacer()
        } else if items.isEmpty {
            EmptyStateView(title: "Ничего не нашли", text: "Попробуйте изменить запрос или фильтры")
            Spacer()
        } else {
            ScrollView {
                LazyVStack(spacing: 12) {
                    ForEach(items) { listing in
                        NavigationLink(value: Route.listing(listing.id)) { ListingCardView(listing: listing) }
                            .buttonStyle(.plain)
                    }
                    if cursor != nil {
                        ProgressView().padding().task { await load(more: true) }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 24)
            }
            .refreshable { await load(more: false) }
        }
    }

    private var filters: some View {
        NavigationStack {
            Form {
                Section("Сортировка") {
                    Picker("Сортировка", selection: $sort) {
                        ForEach(Labels.sorts, id: \.0) { Text($0.1).tag($0.0) }
                    }
                    .pickerStyle(.inline)
                    .labelsHidden()
                }
                Section("Скидка не меньше \(Int(minDiscount))%") {
                    Slider(value: $minDiscount, in: 0...50, step: 5)
                }
                Section("Номинал, ₽") {
                    TextField("от", text: $faceMin).keyboardType(.numberPad)
                    TextField("до", text: $faceMax).keyboardType(.numberPad)
                }
                Section {
                    Button("Сбросить", role: .destructive) {
                        minDiscount = 0
                        faceMin = ""
                        faceMax = ""
                        sort = "discount"
                        showFilters = false
                        version += 1
                    }
                }
            }
            .navigationTitle("Фильтры")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Показать") {
                        showFilters = false
                        version += 1
                    }
                }
            }
        }
    }

    private func load(more: Bool) async {
        if !more { loading = true }
        defer { loading = false }
        do {
            let page = try await state.api.catalog(
                q: query.trimmingCharacters(in: .whitespaces).isEmpty ? nil : query.trimmingCharacters(in: .whitespaces),
                category: category.isEmpty ? nil : category,
                sort: sort,
                minDiscount: minDiscount > 0 ? Int(minDiscount) : nil,
                faceMin: Int(faceMin).map { $0 * 100 },
                faceMax: Int(faceMax).map { $0 * 100 },
                cursor: more ? cursor : nil
            )
            items = more ? items + page.items : page.items
            total = page.total
            cursor = page.nextCursor
            error = nil
        } catch {
            self.error = error.localizedDescription
        }
    }
}

struct ListingView: View {
    @EnvironmentObject var state: AppState
    let id: String
    @State private var listing: Listing? = nil
    @State private var similar: [Listing] = []
    @State private var error: String? = nil
    @State private var buying = false
    @State private var paymentDeal: String? = nil
    @State private var needPhone = false
    @State private var idempotencyKey = UUID().uuidString

    var body: some View {
        Group {
            if let l = listing {
                VStack(spacing: 0) {
                    ScrollView {
                        VStack(alignment: .leading, spacing: 16) { details(l) }.padding(20)
                    }
                    BottomBar {
                        ErrorBanner(message: error)
                        buyButton(l)
                        Text("Бронь на 15 минут · оплата картой или СБП")
                            .font(Typo.secondary).foregroundStyle(Palette.ink600).frame(maxWidth: .infinity)
                    }
                }
            } else if let error {
                ErrorBanner(message: error).padding(20)
                Spacer()
            } else {
                ProgressView()
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background(Palette.ground)
        .screenTitle("Сертификат")
        .task(id: id) {
            do {
                listing = try await state.api.listing(id)
                similar = (try? await state.api.similar(id)) ?? []
            } catch let e as APIError where e.status == 404 {
                error = "Сертификат не найден или уже продан"
            } catch {
                self.error = error.localizedDescription
            }
        }
        .fullScreenCover(item: Binding(get: { paymentDeal.map { IdBox(id: $0) } }, set: { paymentDeal = $0?.id })) { box in
            PaymentView(dealId: box.id) {
                paymentDeal = nil
                state.open(.deal(box.id))
            }
            .environmentObject(state)
        }
        .navigationDestination(isPresented: $needPhone) { PhoneView() }
    }

    @ViewBuilder
    private func details(_ l: Listing) -> some View {
        HStack(spacing: 14) {
            StoreTile(store: l.store, size: 56)
            VStack(alignment: .leading) {
                Text(l.store.name).font(Typo.screen)
                Text(Labels.category(l.store.category)).font(Typo.secondary).foregroundStyle(Palette.ink600)
            }
            Spacer()
            BadgeView(text: "−\(l.discountPercent)%", tone: .primary)
        }
        HStack(spacing: 12) {
            Text(Fmt.rub(l.price)).font(Typo.display)
            BadgeView(text: "Экономия \(Fmt.rub(l.savings))", tone: .trust)
        }
        HStack(spacing: 8) {
            StatBox(label: "НОМИНАЛ", value: Fmt.rub(l.faceValue))
            StatBox(label: "ОСТАТОК", value: Fmt.rub(l.balance))
            StatBox(label: "ДЕЙСТВУЕТ ДО", value: Fmt.date(l.expiresOn))
        }
        if let v = l.verification {
            BannerView(
                tone: .trust,
                title: v.method == "api" ? "Проверено через магазин" : "Проверено модератором Certify",
                text: "\(Fmt.date(v.verifiedAt)) · остаток \(Fmt.rub(l.balance)) подтверждён"
            )
        }
        if l.daysToExpiry <= 14 {
            BannerView(tone: .warning, title: "Сгорает через \(l.daysToExpiry) \(Fmt.plural(l.daysToExpiry, "день", "дня", "дней"))", text: "Успейте воспользоваться сертификатом", icon: nil)
        }
        NavigationLink(value: Route.seller(l.seller.id)) { SellerRow(seller: l.seller) }.buttonStyle(.plain)
        CardBox {
            Text("Безопасная сделка").font(Typo.subtitle).padding(.bottom, 12)
            NumberedSteps(steps: Labels.safeDealSteps)
        }
        if !similar.isEmpty {
            Text("Похожие сертификаты").font(Typo.subtitle)
            ForEach(similar) { s in
                NavigationLink(value: Route.listing(s.id)) { ListingCardView(listing: s) }.buttonStyle(.plain)
            }
        }
    }

    @ViewBuilder
    private func buyButton(_ l: Listing) -> some View {
        let mine = state.me?.id == l.seller.id
        let title = mine ? "Это ваш сертификат" : (l.status != "active" ? "Сейчас забронирован" : "Купить за \(Fmt.rub(l.price))")
        PrimaryButton(title: title, loading: buying, enabled: !mine && l.status == "active") {
            guard state.me != nil else {
                state.guest = false
                return
            }
            Task {
                buying = true
                error = nil
                defer { buying = false }
                do {
                    let deal = try await state.api.createDeal(listingId: l.id, key: idempotencyKey)
                    paymentDeal = deal.id
                } catch let e as APIError where e.code == "phone_not_verified" {
                    needPhone = true
                } catch {
                    self.error = error.localizedDescription
                }
            }
        }
    }
}

struct IdBox: Identifiable {
    let id: String
}

struct SellerRow: View {
    let seller: PublicUser

    var body: some View {
        CardBox {
            HStack(spacing: 12) {
                AvatarView(name: seller.displayName)
                VStack(alignment: .leading, spacing: 2) {
                    Text(seller.displayName).font(Typo.bodyStrong).foregroundStyle(Palette.ink900)
                    Text(subtitle).font(Typo.secondary).foregroundStyle(Palette.ink600)
                }
                Spacer()
                Image(systemName: "chevron.right").foregroundStyle(Palette.ink500)
            }
        }
    }

    private var subtitle: String {
        var parts: [String] = []
        if seller.rating != nil { parts.append(Fmt.rating(seller.rating)) }
        parts.append("\(seller.dealsCount) \(Fmt.plural(seller.dealsCount, "сделка", "сделки", "сделок"))")
        if seller.phoneVerified { parts.append("телефон подтверждён") }
        return parts.joined(separator: " · ")
    }
}

struct SellerView: View {
    @EnvironmentObject var state: AppState
    let id: String
    @State private var user: PublicUser? = nil
    @State private var reviews: [Review] = []
    @State private var error: String? = nil

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                ErrorBanner(message: error)
                if let u = user {
                    CardBox {
                        HStack(spacing: 14) {
                            AvatarView(name: u.displayName, size: 56)
                            VStack(alignment: .leading) {
                                Text(u.displayName).font(Typo.screen)
                                Text("на Certify с \(Fmt.date(u.memberSince))").font(Typo.secondary).foregroundStyle(Palette.ink600)
                            }
                        }
                        HStack(spacing: 8) {
                            StatBox(label: "РЕЙТИНГ", value: Fmt.rating(u.rating))
                            StatBox(label: "СДЕЛОК", value: "\(u.dealsCount)")
                            StatBox(label: "ТЕЛЕФОН", value: u.phoneVerified ? "Подтверждён" : "Нет")
                        }
                        .padding(.top, 12)
                    }
                    Text("Отзывы · \(u.reviewsCount)").font(Typo.subtitle)
                    if reviews.isEmpty {
                        EmptyStateView(title: "Отзывов пока нет", text: "Они появятся после завершённых сделок")
                    }
                    ForEach(reviews) { r in
                        CardBox {
                            HStack {
                                Text(r.author.displayName).font(Typo.bodyStrong)
                                Spacer()
                                Text(Fmt.date(r.createdAt)).font(Typo.secondary).foregroundStyle(Palette.ink600)
                            }
                            Text(String(repeating: "★", count: r.score) + String(repeating: "☆", count: max(0, 5 - r.score)))
                                .foregroundStyle(Palette.warning)
                            if let text = r.text, !text.isEmpty { Text(text).font(Typo.secondary).foregroundStyle(Palette.ink600) }
                        }
                    }
                } else if error == nil {
                    ProgressView().frame(maxWidth: .infinity)
                }
            }
            .padding(20)
        }
        .background(Palette.ground)
        .screenTitle("Продавец")
        .task {
            do {
                user = try await state.api.user(id)
                reviews = try await state.api.reviews(id).items
            } catch {
                self.error = error.localizedDescription
            }
        }
    }
}
