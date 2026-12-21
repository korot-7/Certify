import SwiftUI
import WebKit

struct InterceptingWebView: UIViewRepresentable {
    let url: URL
    let onCertifyURL: (URL) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onCertifyURL: onCertifyURL) }

    func makeUIView(context: Context) -> WKWebView {
        let view = WKWebView()
        view.navigationDelegate = context.coordinator
        view.load(URLRequest(url: url))
        return view
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    final class Coordinator: NSObject, WKNavigationDelegate {
        let onCertifyURL: (URL) -> Void
        private var handled = false

        init(onCertifyURL: @escaping (URL) -> Void) {
            self.onCertifyURL = onCertifyURL
        }

        private func handle(_ url: URL?) -> Bool {
            guard let url, url.scheme == "certify" else { return false }
            if !handled {
                handled = true
                DispatchQueue.main.async { self.onCertifyURL(url) }
            }
            return true
        }

        func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            decisionHandler(handle(navigationAction.request.url) ? .cancel : .allow)
        }

        func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
            let failing = (error as NSError).userInfo[NSURLErrorFailingURLErrorKey] as? URL
            _ = handle(failing)
        }
    }
}

struct PaymentView: View {
    @EnvironmentObject var state: AppState
    let dealId: String
    let onDone: () -> Void
    @State private var url: URL? = nil
    @State private var error: String? = nil
    @State private var finishing = false

    var body: some View {
        NavigationStack {
            Group {
                if let error {
                    VStack { ErrorBanner(message: error); Spacer() }.padding(20)
                } else if let url, !finishing {
                    InterceptingWebView(url: url) { _ in
                        finishing = true
                        Task { await finish() }
                    }
                } else {
                    ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            }
            .screenTitle("Оплата")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Закрыть") { onDone() } }
            }
        }
        .task {
            do {
                var deal = try await state.api.deal(dealId)
                if deal.status != "reserved" {
                    onDone()
                    return
                }
                if deal.payment?.status == "failed" || deal.payment?.confirmationUrl == nil {
                    deal = try await state.api.retryPayment(dealId)
                }
                url = deal.payment?.confirmationUrl.flatMap(URL.init(string:))
            } catch {
                self.error = error.localizedDescription
            }
        }
    }

    private func finish() async {
        for _ in 0..<10 {
            if let d = try? await state.api.deal(dealId), d.status != "reserved" || d.payment?.status == "failed" { break }
            try? await Task.sleep(nanoseconds: 700_000_000)
        }
        onDone()
    }
}

struct CardBindingView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.dismiss) private var dismiss
    @State private var url: URL? = nil
    @State private var error: String? = nil
    @State private var binding = false

    var body: some View {
        NavigationStack {
            Group {
                if let error {
                    VStack { ErrorBanner(message: error); Spacer() }.padding(20)
                } else if let url, !binding {
                    InterceptingWebView(url: url) { result in
                        guard let token = URLComponents(url: result, resolvingAgainstBaseURL: false)?.queryItems?.first(where: { $0.name == "token" })?.value else { return }
                        binding = true
                        Task {
                            do {
                                try await state.api.bindCard(token: token)
                                await state.loadMe()
                                dismiss()
                            } catch {
                                binding = false
                                self.error = error.localizedDescription
                            }
                        }
                    }
                } else {
                    ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            }
            .screenTitle("Карта для выплат")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Закрыть") { dismiss() } }
            }
        }
        .task {
            do {
                url = URL(string: try await state.api.cardWidget().widgetUrl)
            } catch {
                self.error = error.localizedDescription
            }
        }
    }
}
