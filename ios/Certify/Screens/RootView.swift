import SwiftUI

struct RootView: View {
    @EnvironmentObject var state: AppState

    var body: some View {
        Group {
            if !state.ready {
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity).background(Palette.ground)
            } else if state.me == nil && !state.guest {
                AuthFlow()
            } else {
                MainTabs()
            }
        }
        .task { await state.bootstrap() }
    }
}

struct RouteView: View {
    let route: Route

    var body: some View {
        switch route {
        case .listing(let id): ListingView(id: id)
        case .seller(let id): SellerView(id: id)
        case .deal(let id): DealView(id: id)
        case .dispute(let id): DisputeView(id: id)
        case .openDispute(let id): OpenDisputeView(dealId: id)
        case .review(let id): ReviewView(dealId: id)
        case .payouts: PayoutsView()
        case .referral: ReferralView()
        case .sessions: SessionsView()
        case .phone: PhoneView()
        case .server: ServerView()
        }
    }
}

struct MainTabs: View {
    @EnvironmentObject var state: AppState

    var body: some View {
        VStack(spacing: 0) {
            ZStack {
                switch state.tab {
                case .catalog:
                    NavigationStack(path: $state.catalogPath) {
                        CatalogView().navigationDestination(for: Route.self) { RouteView(route: $0) }
                    }
                case .deals:
                    NavigationStack(path: $state.dealsPath) {
                        Protected { DealsView() }.navigationDestination(for: Route.self) { RouteView(route: $0) }
                    }
                case .notifications:
                    NavigationStack(path: $state.notificationsPath) {
                        Protected { NotificationsView() }.navigationDestination(for: Route.self) { RouteView(route: $0) }
                    }
                case .profile:
                    NavigationStack(path: $state.profilePath) {
                        Protected { ProfileView() }.navigationDestination(for: Route.self) { RouteView(route: $0) }
                    }
                }
            }
            .frame(maxHeight: .infinity)
            TabBar()
        }
        .background(Palette.ground)
        .fullScreenCover(isPresented: $state.showSell) {
            Protected { SellFlow() }.environmentObject(state)
        }
    }
}

struct Protected<Content: View>: View {
    @EnvironmentObject var state: AppState
    @ViewBuilder let content: Content

    var body: some View {
        if state.me == nil {
            VStack(spacing: 12) {
                Spacer()
                Text("Войдите в Certify").font(Typo.screen)
                Text("Чтобы покупать, продавать и следить за сделками, нужен аккаунт")
                    .font(Typo.secondary).foregroundStyle(Palette.ink600).multilineTextAlignment(.center)
                PrimaryButton(title: "Войти или зарегистрироваться") {
                    state.showSell = false
                    state.guest = false
                }
                Spacer()
            }
            .padding(20)
            .frame(maxWidth: .infinity)
            .background(Palette.ground)
        } else {
            content
        }
    }
}

struct TabBar: View {
    @EnvironmentObject var state: AppState

    var body: some View {
        HStack(spacing: 0) {
            item("Каталог", "square.grid.2x2", .catalog)
            item("Сделки", "arrow.left.arrow.right", .deals)
            Button { state.showSell = true } label: {
                VStack(spacing: 2) {
                    Circle().fill(Palette.primary).frame(width: 44, height: 44)
                        .overlay(Image(systemName: "plus").font(.system(size: 20, weight: .bold)).foregroundStyle(.white))
                    Text("Продать").font(.custom("Inter", size: 11).weight(.semibold)).foregroundStyle(Palette.primary)
                }
                .frame(maxWidth: .infinity)
            }
            item("Уведомл.", "bell", .notifications, badge: state.me?.unreadNotifications ?? 0)
            item("Профиль", "person", .profile)
        }
        .padding(.top, 8)
        .padding(.bottom, 4)
        .background {
            Color.white
                .shadow(color: Palette.ink900.opacity(0.08), radius: 10, x: 0, y: -2)
                .ignoresSafeArea(edges: .bottom)
        }
    }

    private func item(_ title: String, _ icon: String, _ tab: AppTab, badge: Int = 0) -> some View {
        let selected = state.tab == tab
        return Button {
            if state.tab == tab {
                switch tab {
                case .catalog: state.catalogPath = NavigationPath()
                case .deals: state.dealsPath = NavigationPath()
                case .notifications: state.notificationsPath = NavigationPath()
                case .profile: state.profilePath = NavigationPath()
                }
            }
            state.tab = tab
        } label: {
            VStack(spacing: 4) {
                Image(systemName: icon)
                    .font(.system(size: 20))
                    .overlay(alignment: .topTrailing) {
                        if badge > 0 {
                            Text(badge > 9 ? "9+" : "\(badge)")
                                .font(.system(size: 9, weight: .bold))
                                .foregroundStyle(.white)
                                .padding(3)
                                .background(Palette.danger, in: Circle())
                                .offset(x: 10, y: -6)
                        }
                    }
                Text(title).font(.custom("Inter", size: 11).weight(.semibold))
            }
            .foregroundStyle(selected ? Palette.primary : Palette.ink500)
            .frame(maxWidth: .infinity)
        }
    }
}
