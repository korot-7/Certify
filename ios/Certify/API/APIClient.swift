import Foundation
import UIKit

struct APIError: LocalizedError {
    let status: Int
    let code: String
    let message: String

    var errorDescription: String? { message }
}

private struct ErrorEnvelope: Decodable {
    struct Body: Decodable {
        let code: String
        let message: String
    }
    let error: Body
}

@MainActor
final class APIClient {
    static let defaultURL = "http://localhost:8000"

    private let session: URLSession
    private let decoder: JSONDecoder
    private var accessToken: String?
    private var refreshTask: Task<Bool, Never>?
    var onSessionLost: (() -> Void)?

    init() {
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 30
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        session = URLSession(configuration: config)
        decoder = JSONDecoder()
        decoder.keyDecodingStrategy = .convertFromSnakeCase
    }

    var baseURL: String {
        get { UserDefaults.standard.string(forKey: "api_url") ?? APIClient.defaultURL }
        set { UserDefaults.standard.set(newValue.trimmingCharacters(in: CharacterSet(charactersIn: "/ ")), forKey: "api_url") }
    }

    var hasSession: Bool { Keychain.get("refresh_token") != nil }

    private var deviceName: String { "iOS \(UIDevice.current.model) \(UIDevice.current.systemVersion)" }

    private var deviceToken: String {
        if let token = UserDefaults.standard.string(forKey: "device_token") { return token }
        let token = UUID().uuidString
        UserDefaults.standard.set(token, forKey: "device_token")
        return token
    }

    func save(_ tokens: Tokens) {
        accessToken = tokens.accessToken
        if let refresh = tokens.refreshToken { Keychain.set(refresh, for: "refresh_token") }
    }

    func clearSession() {
        accessToken = nil
        Keychain.set(nil, for: "refresh_token")
    }

    func refresh() async -> Bool {
        if let task = refreshTask { return await task.value }
        let task = Task<Bool, Never> { [weak self] in
            guard let self, let token = Keychain.get("refresh_token") else { return false }
            do {
                let tokens: Tokens = try await self.raw("POST", "/auth/refresh", body: ["refresh_token": token], auth: false)
                self.save(tokens)
                return true
            } catch let error as APIError {
                if error.status == 401 { self.clearSession() }
                return false
            } catch {
                return false
            }
        }
        refreshTask = task
        let result = await task.value
        refreshTask = nil
        return result
    }

    private func makeBody(_ body: Any?) throws -> Data? {
        guard let body else { return nil }
        return try JSONSerialization.data(withJSONObject: body)
    }

    private func raw<T: Decodable>(_ method: String, _ path: String, body: Any? = nil, auth: Bool = true, headers: [String: String] = [:]) async throws -> T {
        guard let url = URL(string: baseURL + "/api/v1" + path) else {
            throw APIError(status: 0, code: "bad_url", message: "Неверный адрес сервера")
        }
        var request = URLRequest(url: url)
        request.httpMethod = method
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let data = try makeBody(body) {
            request.httpBody = data
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        } else if method != "GET" && method != "DELETE" {
            request.httpBody = Data("{}".utf8)
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        headers.forEach { request.setValue($0.value, forHTTPHeaderField: $0.key) }
        if auth, let token = accessToken { request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await session.data(for: request)
        } catch {
            throw APIError(status: 0, code: "network", message: "Нет связи с сервером \(baseURL). Проверьте адрес в профиле")
        }
        let status = (response as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(status) else {
            if let envelope = try? decoder.decode(ErrorEnvelope.self, from: data) {
                throw APIError(status: status, code: envelope.error.code, message: envelope.error.message)
            }
            throw APIError(status: status, code: "http_\(status)", message: "Ошибка сервера (\(status))")
        }
        if T.self == EmptyResponse.self || data.isEmpty {
            if let empty = EmptyResponse() as? T { return empty }
        }
        do {
            return try decoder.decode(T.self, from: data)
        } catch {
            throw APIError(status: status, code: "decode", message: "Не удалось разобрать ответ сервера")
        }
    }

    private func call<T: Decodable>(_ method: String, _ path: String, body: Any? = nil, auth: Bool = true, headers: [String: String] = [:]) async throws -> T {
        if auth && accessToken == nil && hasSession { _ = await refresh() }
        do {
            return try await raw(method, path, body: body, auth: auth, headers: headers)
        } catch let error as APIError where error.status == 401 && auth && hasSession {
            if await refresh() {
                return try await raw(method, path, body: body, auth: auth, headers: headers)
            }
            onSessionLost?()
            throw error
        }
    }

    private func query(_ items: [(String, Any?)]) -> String {
        var components = URLComponents()
        components.queryItems = items.compactMap { key, value in
            guard let value else { return nil }
            let text = "\(value)"
            return text.isEmpty ? nil : URLQueryItem(name: key, value: text)
        }
        let q = components.percentEncodedQuery ?? ""
        return q.isEmpty ? "" : "?" + q
    }

    func login(email: String, password: String) async throws {
        let tokens: Tokens = try await call("POST", "/auth/login", body: ["email": email, "password": password, "device_name": deviceName], auth: false)
        save(tokens)
    }

    func register(email: String, password: String, referral: String?) async throws {
        var body: [String: Any] = ["email": email, "password": password, "accept_terms": true]
        if let referral, !referral.isEmpty { body["referral_code"] = referral }
        let _: JSONValueMap = try await call("POST", "/auth/register", body: body, auth: false)
    }

    func resendEmail(_ email: String) async throws {
        let _: EmptyResponse = try await call("POST", "/auth/email/resend", body: ["email": email], auth: false)
    }

    func verifyEmail(email: String, code: String) async throws {
        let tokens: Tokens = try await call("POST", "/auth/email/verify", body: ["email": email, "code": code, "device_name": deviceName], auth: false)
        save(tokens)
    }

    func forgotPassword(_ email: String) async throws {
        let _: EmptyResponse = try await call("POST", "/auth/password/forgot", body: ["email": email], auth: false)
    }

    func resetPassword(email: String, code: String, password: String) async throws {
        let _: EmptyResponse = try await call("POST", "/auth/password/reset", body: ["email": email, "code": code, "new_password": password], auth: false)
    }

    func sendPhoneCode(_ phone: String) async throws {
        let _: JSONValueMap = try await call("POST", "/auth/phone/send-code", body: ["phone": phone])
    }

    func verifyPhone(_ phone: String, code: String) async throws {
        let tokens: Tokens = try await call("POST", "/auth/phone/verify", body: ["phone": phone, "code": code])
        save(tokens)
    }

    func logout(all: Bool) async {
        let _: EmptyResponse? = try? await call("POST", all ? "/auth/logout-all" : "/auth/logout")
        clearSession()
    }

    func me() async throws -> Me { try await call("GET", "/me") }

    func updateMe(_ fields: [String: Any]) async throws -> Me { try await call("PATCH", "/me", body: fields) }

    func registerDevice() async {
        let _: EmptyResponse? = try? await call("POST", "/me/devices", body: ["platform": "ios", "push_token": "ios-" + deviceToken])
    }

    func stores(_ q: String?) async throws -> [Store] { try await call("GET", "/stores" + query([("q", q)]), auth: false) }

    func catalog(q: String?, category: String?, sort: String, minDiscount: Int?, faceMin: Int?, faceMax: Int?, cursor: String?) async throws -> CatalogPage {
        try await call("GET", "/listings" + query([
            ("q", q), ("category", category), ("sort", sort), ("min_discount", minDiscount),
            ("face_min", faceMin), ("face_max", faceMax), ("cursor", cursor), ("limit", 20),
        ]), auth: false)
    }

    func listing(_ id: String) async throws -> Listing { try await call("GET", "/listings/\(id)", auth: false) }

    func similar(_ id: String) async throws -> [Listing] { try await call("GET", "/listings/\(id)/similar", auth: false) }

    func priceHint(_ storeId: String) async throws -> PriceHint { try await call("GET", "/stores/\(storeId)/price-hint") }

    func createListing(storeId: String, code: String?, pin: String?, fileKey: String?, faceValue: Int, balance: Int, expiresOn: String, price: Int) async throws -> CreateListingResult {
        var body: [String: Any] = ["store_id": storeId, "face_value": faceValue, "balance": balance, "expires_on": expiresOn, "price": price]
        if let code { body["code"] = code }
        if let pin { body["pin"] = pin }
        if let fileKey { body["file_key"] = fileKey }
        return try await call("POST", "/listings", body: body)
    }

    func myListings() async throws -> Page<Listing> { try await call("GET", "/me/listings?limit=100") }

    func changePrice(_ id: String, price: Int) async throws -> Listing { try await call("PATCH", "/listings/\(id)", body: ["price": price]) }

    func withdraw(_ id: String) async throws -> Listing { try await call("POST", "/listings/\(id)/withdraw") }

    func acceptBalance(_ id: String, price: Int) async throws -> Listing { try await call("POST", "/listings/\(id)/accept-balance", body: ["price": price]) }

    func upload(purpose: String, data: Data) async throws -> String {
        let ticket: UploadTicket = try await call("POST", "/uploads", body: ["purpose": purpose, "content_type": "image/jpeg", "size": data.count])
        guard let url = URL(string: ticket.uploadUrl) else { throw APIError(status: 0, code: "bad_url", message: "Неверная ссылка загрузки") }
        var request = URLRequest(url: url)
        request.httpMethod = "PUT"
        request.setValue("image/jpeg", forHTTPHeaderField: "Content-Type")
        let (_, response) = try await session.upload(for: request, from: data)
        guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
            throw APIError(status: 0, code: "upload_failed", message: "Не удалось загрузить файл")
        }
        return ticket.fileKey
    }

    func createDeal(listingId: String, key: String) async throws -> Deal {
        try await call("POST", "/deals", body: ["listing_id": listingId, "return_url": "certify://payment-result"], headers: ["Idempotency-Key": key])
    }

    func deal(_ id: String) async throws -> Deal { try await call("GET", "/deals/\(id)") }

    func myDeals(role: String) async throws -> Page<Deal> { try await call("GET", "/me/deals?role=\(role)&limit=100") }

    func code(_ dealId: String) async throws -> CodeView { try await call("GET", "/deals/\(dealId)/code") }

    func confirm(_ dealId: String) async throws -> Deal {
        try await call("POST", "/deals/\(dealId)/confirm", headers: ["Idempotency-Key": UUID().uuidString])
    }

    func cancel(_ dealId: String) async throws -> Deal { try await call("POST", "/deals/\(dealId)/cancel") }

    func retryPayment(_ dealId: String) async throws -> Deal {
        try await call("POST", "/deals/\(dealId)/pay", body: ["return_url": "certify://payment-result"])
    }

    func openDispute(dealId: String, reason: String, comment: String, attachments: [String]) async throws -> Dispute {
        try await call("POST", "/deals/\(dealId)/dispute", body: ["reason": reason, "comment": comment, "attachment_keys": attachments])
    }

    func dispute(_ id: String) async throws -> Dispute { try await call("GET", "/disputes/\(id)") }

    func sendDisputeMessage(_ id: String, text: String, attachments: [String]) async throws {
        let _: JSONValueMap = try await call("POST", "/disputes/\(id)/messages", body: ["text": text, "attachment_keys": attachments])
    }

    func review(dealId: String, score: Int, text: String) async throws {
        let _: JSONValueMap = try await call("POST", "/deals/\(dealId)/review", body: ["score": score, "text": text])
    }

    func user(_ id: String) async throws -> PublicUser { try await call("GET", "/users/\(id)", auth: false) }

    func reviews(_ userId: String) async throws -> Page<Review> { try await call("GET", "/users/\(userId)/reviews?limit=50", auth: false) }

    func notifications() async throws -> Page<AppNotification> { try await call("GET", "/me/notifications?limit=100") }

    func readAll() async throws { let _: EmptyResponse = try await call("POST", "/me/notifications/read-all") }

    func read(_ id: String) async throws { let _: EmptyResponse = try await call("POST", "/me/notifications/\(id)/read") }

    func payoutMethods() async throws -> [PayoutMethod] { try await call("GET", "/me/payout-methods") }

    func cardWidget() async throws -> WidgetUrl { try await call("POST", "/me/payout-methods/widget", body: ["return_url": "certify://card-bound"]) }

    func bindCard(token: String) async throws { let _: PayoutMethod = try await call("POST", "/me/payout-methods", body: ["provider_token": token]) }

    func unbindCard(_ id: String) async throws { let _: EmptyResponse = try await call("DELETE", "/me/payout-methods/\(id)") }

    func payouts() async throws -> Page<Payout> { try await call("GET", "/me/payouts?limit=50") }

    func referral() async throws -> Referral { try await call("GET", "/me/referral") }

    func sessions() async throws -> [SessionInfo] { try await call("GET", "/me/sessions") }
}

typealias JSONValueMap = [String: JSONValue]
