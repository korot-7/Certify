import SwiftUI

enum Route: Hashable {
    case listing(String)
    case seller(String)
    case deal(String)
    case dispute(String)
    case openDispute(String)
    case review(String)
    case payouts
    case referral
    case sessions
    case phone
    case server
}

enum AppTab: Hashable {
    case catalog, deals, notifications, profile
}

@MainActor
final class AppState: ObservableObject {
    let api = APIClient()
    @Published var me: Me?
    @Published var ready = false
    @Published var guest = false
    @Published var tab: AppTab = .catalog
    @Published var catalogPath = NavigationPath()
    @Published var dealsPath = NavigationPath()
    @Published var notificationsPath = NavigationPath()
    @Published var profilePath = NavigationPath()
    @Published var showSell = false
    @Published var showAuth = false

    init() {
        api.onSessionLost = { [weak self] in self?.me = nil }
    }

    func bootstrap() async {
        if api.hasSession, await api.refresh() {
            await loadMe()
        }
        ready = true
    }

    @discardableResult
    func loadMe() async -> Me? {
        do {
            me = try await api.me()
            await api.registerDevice()
        } catch let error as APIError where error.status == 401 {
            me = nil
        } catch {}
        return me
    }

    func logout(all: Bool = false) async {
        await api.logout(all: all)
        me = nil
        guest = false
        tab = .catalog
        catalogPath = NavigationPath()
        dealsPath = NavigationPath()
        notificationsPath = NavigationPath()
        profilePath = NavigationPath()
    }

    func open(_ route: Route) {
        switch tab {
        case .catalog: catalogPath.append(route)
        case .deals: dealsPath.append(route)
        case .notifications: notificationsPath.append(route)
        case .profile: profilePath.append(route)
        }
    }

    func handle(url: URL) {
        guard url.scheme == "certify", let host = url.host else { return }
        let id = url.pathComponents.dropFirst().first
        switch host {
        case "listings":
            if let id { tab = .catalog; catalogPath.append(Route.listing(id)) }
        case "deals":
            if let id { tab = .deals; dealsPath.append(Route.deal(id)) }
        default:
            break
        }
    }
}
