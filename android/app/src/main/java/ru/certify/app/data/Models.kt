package ru.certify.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class Store(
    val id: String,
    val name: String,
    val category: String,
    val logoUrl: String? = null,
    val brandColor: String? = null,
    val hasPin: Boolean = false,
    val autoVerification: Boolean = false,
)

@Serializable
data class PublicUser(
    val id: String,
    val displayName: String,
    val rating: Double? = null,
    val reviewsCount: Int = 0,
    val dealsCount: Int = 0,
    val phoneVerified: Boolean = false,
    val memberSince: String? = null,
)

@Serializable
data class Verification(val method: String, val verifiedAt: String? = null)

@Serializable
data class Listing(
    val id: String,
    val store: Store,
    val faceValue: Long,
    val balance: Long,
    val price: Long,
    val discountPercent: Int,
    val savings: Long,
    val expiresOn: String,
    val daysToExpiry: Long,
    val status: String,
    val verification: Verification? = null,
    val seller: PublicUser,
    val reservedUntil: String? = null,
    val commissionRate: Double? = null,
    val commission: Long? = null,
    val payoutAmount: Long? = null,
    val rejectReason: String? = null,
    val apiBalance: Long? = null,
    val manualCheck: Boolean = false,
    val viewsCount: Int = 0,
    val createdAt: String? = null,
)

@Serializable
data class CatalogPage(val items: List<Listing>, val nextCursor: String? = null, val total: Int = 0)

@Serializable
data class Page<T>(val items: List<T>, val nextCursor: String? = null)

@Serializable
data class Tokens(val accessToken: String, val accessExpiresIn: Long, val refreshToken: String? = null)

@Serializable
data class RegisterResult(val userId: String, val codeExpiresInSec: Int)

@Serializable
data class Me(
    val id: String,
    val email: String,
    val phone: String? = null,
    val phoneVerified: Boolean = false,
    val displayName: String,
    val role: String,
    val status: String,
    val rating: Double? = null,
    val reviewsCount: Int = 0,
    val dealsCount: Int = 0,
    val notifyPush: Boolean = true,
    val notifyEmail: Boolean = true,
    val referralCode: String? = null,
    val commissionDiscounts: Int = 0,
    val unreadNotifications: Int? = null,
    val payoutCardMask: String? = null,
)

@Serializable
data class PaymentInfo(val confirmationUrl: String? = null, val status: String? = null)

@Serializable
data class Deal(
    val id: String,
    val number: Long,
    val listing: Listing,
    val role: String,
    val status: String,
    val amount: Long,
    val commission: Long? = null,
    val payoutAmount: Long? = null,
    val payoutStatus: String? = null,
    val reservedUntil: String? = null,
    val codeRevealedAt: String? = null,
    val confirmDeadline: String? = null,
    val completedAt: String? = null,
    val completionType: String? = null,
    val payment: PaymentInfo? = null,
    val disputeId: String? = null,
    val disputeStatus: String? = null,
    val counterparty: PublicUser? = null,
    val canReview: Boolean = false,
    val reviewLeft: Boolean = false,
    val createdAt: String? = null,
)

@Serializable
data class CodeView(val code: String? = null, val pin: String? = null, val fileUrl: String? = null, val confirmDeadline: String? = null)

@Serializable
data class StoreCheck(
    val status: String? = null,
    val balance: Long? = null,
    val lastRedeemedAt: String? = null,
    val checkedAt: String? = null,
    val hint: String? = null,
    val hintText: String? = null,
)

@Serializable
data class DisputeMessage(
    val id: String,
    val authorRole: String,
    val authorName: String,
    val text: String,
    val attachments: List<String> = emptyList(),
    val createdAt: String,
)

@Serializable
data class Dispute(
    val id: String,
    val dealId: String,
    val dealNumber: Long,
    val reason: String,
    val status: String,
    val sellerDeadline: String? = null,
    val storeCheckResult: StoreCheck? = null,
    val resolution: String? = null,
    val refundAmount: Long? = null,
    val resolutionText: String? = null,
    val createdAt: String,
    val resolvedAt: String? = null,
    val messages: List<DisputeMessage> = emptyList(),
)

@Serializable
data class PriceHint(val medianDiscountPercent: Double? = null, val salesCount: Int = 0, val medianDaysToSell: Double? = null)

@Serializable
data class CreateListingResult(
    val id: String,
    val status: String,
    val commission: Long,
    val payoutAmount: Long,
    val commissionRate: Double,
)

@Serializable
data class UploadTicket(val uploadUrl: String, val fileKey: String)

@Serializable
data class PayoutMethod(val id: String, val cardMask: String, val isDefault: Boolean, val createdAt: String? = null)

@Serializable
data class Payout(
    val id: String,
    val dealId: String? = null,
    val dealNumber: Long? = null,
    val amount: Long,
    val cardMask: String? = null,
    val status: String,
    val attempts: Int = 0,
    val lastError: String? = null,
    val createdAt: String,
)

@Serializable
data class Referral(
    val code: String,
    val link: String,
    val invitedCount: Int,
    val rewardedCount: Int,
    val rewardsAvailable: Int,
)

@Serializable
data class SessionInfo(val id: String, val deviceName: String? = null, val ip: String? = null, val createdAt: String, val current: Boolean = false)

@Serializable
data class AppNotification(
    val id: String,
    val type: String,
    val title: String,
    val body: String,
    val payload: Map<String, JsonElement> = emptyMap(),
    val readAt: String? = null,
    val createdAt: String,
)

@Serializable
data class Review(
    val id: String,
    val author: PublicUser,
    val authorRole: String,
    val score: Int,
    val text: String? = null,
    val createdAt: String,
)

@Serializable
data class WidgetUrl(val widgetUrl: String)
