import Foundation

struct Store: Codable, Identifiable, Hashable {
    let id: String
    let name: String
    let category: String
    let logoUrl: String?
    let brandColor: String?
    let hasPin: Bool
    let autoVerification: Bool
}

struct PublicUser: Codable, Identifiable, Hashable {
    let id: String
    let displayName: String
    let rating: Double?
    let reviewsCount: Int
    let dealsCount: Int
    let phoneVerified: Bool
    let memberSince: String?
}

struct Verification: Codable, Hashable {
    let method: String
    let verifiedAt: String?
}

struct Listing: Codable, Identifiable, Hashable {
    let id: String
    let store: Store
    let faceValue: Int
    let balance: Int
    let price: Int
    let discountPercent: Int
    let savings: Int
    let expiresOn: String
    let daysToExpiry: Int
    let status: String
    let verification: Verification?
    let seller: PublicUser
    let reservedUntil: String?
    let commissionRate: Double?
    let commission: Int?
    let payoutAmount: Int?
    let rejectReason: String?
    let apiBalance: Int?
    let manualCheck: Bool?
    let viewsCount: Int?
    let createdAt: String?
}

struct CatalogPage: Codable {
    let items: [Listing]
    let nextCursor: String?
    let total: Int
}

struct Page<T: Codable>: Codable {
    let items: [T]
    let nextCursor: String?
}

struct Tokens: Codable {
    let accessToken: String
    let accessExpiresIn: Int
    let refreshToken: String?
}

struct Me: Codable, Equatable {
    let id: String
    let email: String
    let phone: String?
    let phoneVerified: Bool
    let displayName: String
    let role: String
    let status: String
    let rating: Double?
    let reviewsCount: Int
    let dealsCount: Int
    let notifyPush: Bool
    let notifyEmail: Bool
    let referralCode: String?
    let commissionDiscounts: Int
    let unreadNotifications: Int?
    let payoutCardMask: String?
}

struct PaymentInfo: Codable, Hashable {
    let confirmationUrl: String?
    let status: String?
}

struct Deal: Codable, Identifiable, Hashable {
    let id: String
    let number: Int
    let listing: Listing
    let role: String
    let status: String
    let amount: Int
    let commission: Int?
    let payoutAmount: Int?
    let payoutStatus: String?
    let reservedUntil: String?
    let codeRevealedAt: String?
    let confirmDeadline: String?
    let completedAt: String?
    let completionType: String?
    let payment: PaymentInfo?
    let disputeId: String?
    let disputeStatus: String?
    let counterparty: PublicUser?
    let canReview: Bool
    let reviewLeft: Bool
    let createdAt: String?
}

struct CodeView: Codable {
    let code: String?
    let pin: String?
    let fileUrl: String?
    let confirmDeadline: String?
}

struct StoreCheck: Codable, Hashable {
    let status: String?
    let balance: Int?
    let lastRedeemedAt: String?
    let checkedAt: String?
    let hint: String?
    let hintText: String?
}

struct DisputeMessage: Codable, Identifiable, Hashable {
    let id: String
    let authorRole: String
    let authorName: String
    let text: String
    let attachments: [String]
    let createdAt: String
}

struct Dispute: Codable, Identifiable {
    let id: String
    let dealId: String
    let dealNumber: Int
    let reason: String
    let status: String
    let sellerDeadline: String?
    let storeCheckResult: StoreCheck?
    let resolution: String?
    let refundAmount: Int?
    let resolutionText: String?
    let createdAt: String
    let resolvedAt: String?
    let messages: [DisputeMessage]
}

struct PriceHint: Codable {
    let medianDiscountPercent: Double?
    let salesCount: Int
    let medianDaysToSell: Double?
}

struct CreateListingResult: Codable {
    let id: String
    let status: String
    let commission: Int
    let payoutAmount: Int
    let commissionRate: Double
}

struct UploadTicket: Codable {
    let uploadUrl: String
    let fileKey: String
}

struct PayoutMethod: Codable, Identifiable {
    let id: String
    let cardMask: String
    let isDefault: Bool
}

struct Payout: Codable, Identifiable {
    let id: String
    let dealId: String?
    let dealNumber: Int?
    let amount: Int
    let cardMask: String?
    let status: String
    let attempts: Int
    let lastError: String?
    let createdAt: String
}

struct Referral: Codable {
    let code: String
    let link: String
    let invitedCount: Int
    let rewardedCount: Int
    let rewardsAvailable: Int
}

struct SessionInfo: Codable, Identifiable {
    let id: String
    let deviceName: String?
    let ip: String?
    let createdAt: String
    let current: Bool
}

struct AppNotification: Codable, Identifiable {
    let id: String
    let type: String
    let title: String
    let body: String
    let payload: [String: JSONValue]
    let readAt: String?
    let createdAt: String
}

struct Review: Codable, Identifiable {
    let id: String
    let author: PublicUser
    let authorRole: String
    let score: Int
    let text: String?
    let createdAt: String
}

struct WidgetUrl: Codable {
    let widgetUrl: String
}

struct EmptyResponse: Codable {}

enum JSONValue: Codable, Hashable {
    case string(String)
    case number(Double)
    case bool(Bool)
    case null
    case other

    init(from decoder: Decoder) throws {
        let c = try decoder.singleValueContainer()
        if c.decodeNil() { self = .null }
        else if let v = try? c.decode(Bool.self) { self = .bool(v) }
        else if let v = try? c.decode(Double.self) { self = .number(v) }
        else if let v = try? c.decode(String.self) { self = .string(v) }
        else { self = .other }
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.singleValueContainer()
        switch self {
        case .string(let v): try c.encode(v)
        case .number(let v): try c.encode(v)
        case .bool(let v): try c.encode(v)
        case .null, .other: try c.encodeNil()
        }
    }

    var stringValue: String? {
        if case .string(let v) = self { return v }
        return nil
    }
}
