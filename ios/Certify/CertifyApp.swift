import SwiftUI

@main
struct CertifyApp: App {
    @StateObject private var state = AppState()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(state)
                .tint(Palette.primary)
                .preferredColorScheme(.light)
                .onOpenURL { state.handle(url: $0) }
        }
    }
}
