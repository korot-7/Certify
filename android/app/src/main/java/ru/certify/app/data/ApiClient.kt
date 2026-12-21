package ru.certify.app.data

import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.serializer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

class ApiException(val status: Int, val code: String, override val message: String) : Exception(message)

@OptIn(ExperimentalSerializationApi::class)
val CertifyJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
    namingStrategy = JsonNamingStrategy.SnakeCase
}

class ApiClient(private val store: SessionStore) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json".toMediaType()
    private val refreshLock = Mutex()

    @Volatile
    var accessToken: String? = null
        private set

    var onSessionLost: (() -> Unit)? = null

    val baseUrl: String get() = store.apiUrl

    val hasSession: Boolean get() = store.refreshToken != null

    private fun deviceName() = "Android ${Build.MANUFACTURER} ${Build.MODEL}"

    fun saveTokens(tokens: Tokens) {
        accessToken = tokens.accessToken
        tokens.refreshToken?.let { store.refreshToken = it }
    }

    fun clearSession() {
        accessToken = null
        store.refreshToken = null
    }

    suspend fun refresh(): Boolean {
        refreshLock.withLock {
            val token = store.refreshToken ?: return false
            return try {
            val body = buildJsonObject { put("refresh_token", token) }
            val tokens = raw<Tokens>("POST", "/auth/refresh", body.toString(), serializer(), auth = false)
            saveTokens(tokens)
            true
        } catch (e: ApiException) {
            if (e.status == 401) clearSession()
            false
        }
        }
    }

    private suspend fun <T> raw(
        method: String,
        path: String,
        body: String?,
        deserializer: KSerializer<T>?,
        auth: Boolean = true,
        headers: Map<String, String> = emptyMap(),
    ): T = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(baseUrl + "/api/v1" + path)
        val requestBody: RequestBody? = when {
            body != null -> body.toRequestBody(jsonType)
            method == "POST" || method == "PATCH" || method == "PUT" -> "{}".toRequestBody(jsonType)
            else -> null
        }
        builder.method(method, requestBody)
        builder.header("Accept", "application/json")
        headers.forEach { (k, v) -> builder.header(k, v) }
        if (auth) accessToken?.let { builder.header("Authorization", "Bearer $it") }
        val response = try {
            http.newCall(builder.build()).execute()
        } catch (e: IOException) {
            throw ApiException(0, "network", "Нет связи с сервером ${baseUrl}. Проверьте адрес сервера в профиле")
        }
        response.use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                val error = runCatching { CertifyJson.parseToJsonElement(text).jsonObject["error"]?.jsonObject }.getOrNull()
                throw ApiException(
                    r.code,
                    error?.get("code")?.jsonPrimitive?.contentOrNull ?: "http_${r.code}",
                    error?.get("message")?.jsonPrimitive?.contentOrNull ?: "Ошибка сервера (${r.code})",
                )
            }
            if (deserializer == null || text.isBlank()) Unit as T else CertifyJson.decodeFromString(deserializer, text)
        }
    }

    private suspend fun <T> call(
        method: String,
        path: String,
        body: String? = null,
        deserializer: KSerializer<T>?,
        auth: Boolean = true,
        headers: Map<String, String> = emptyMap(),
    ): T {
        if (auth && accessToken == null && store.refreshToken != null) refresh()
        return try {
            raw(method, path, body, deserializer, auth, headers)
        } catch (e: ApiException) {
            if (e.status == 401 && auth && store.refreshToken != null) {
                if (refresh()) raw(method, path, body, deserializer, auth, headers)
                else {
                    onSessionLost?.invoke()
                    throw e
                }
            } else throw e
        }
    }

    private suspend inline fun <reified T> get(path: String, auth: Boolean = true): T = call("GET", path, null, serializer<T>(), auth)

    private suspend inline fun <reified T> post(path: String, body: JsonObject? = null, auth: Boolean = true, headers: Map<String, String> = emptyMap()): T =
        call("POST", path, body?.toString(), serializer<T>(), auth, headers)

    private suspend fun postUnit(path: String, body: JsonObject? = null) {
        call<Unit>("POST", path, body?.toString(), null)
    }

    private fun q(vararg pairs: Pair<String, Any?>): String {
        val parts = pairs.filter { it.second != null && it.second.toString().isNotEmpty() }
            .map { "${it.first}=${URLEncoder.encode(it.second.toString(), "UTF-8")}" }
        return if (parts.isEmpty()) "" else "?" + parts.joinToString("&")
    }

    suspend fun login(email: String, password: String): Tokens {
        val tokens = post<Tokens>("/auth/login", buildJsonObject {
            put("email", email); put("password", password); put("device_name", deviceName())
        }, auth = false)
        saveTokens(tokens)
        return tokens
    }

    suspend fun register(email: String, password: String, referral: String?): RegisterResult =
        post("/auth/register", buildJsonObject {
            put("email", email); put("password", password); put("accept_terms", true)
            if (!referral.isNullOrBlank()) put("referral_code", referral.trim())
        }, auth = false)

    suspend fun resendEmail(email: String) {
        call<Unit>("POST", "/auth/email/resend", buildJsonObject { put("email", email) }.toString(), null, auth = false)
    }

    suspend fun verifyEmail(email: String, code: String) {
        saveTokens(post("/auth/email/verify", buildJsonObject {
            put("email", email); put("code", code); put("device_name", deviceName())
        }, auth = false))
    }

    suspend fun forgotPassword(email: String) {
        call<Unit>("POST", "/auth/password/forgot", buildJsonObject { put("email", email) }.toString(), null, auth = false)
    }

    suspend fun resetPassword(email: String, code: String, password: String) {
        call<Unit>("POST", "/auth/password/reset", buildJsonObject {
            put("email", email); put("code", code); put("new_password", password)
        }.toString(), null, auth = false)
    }

    suspend fun sendPhoneCode(phone: String) {
        call<JsonObject>("POST", "/auth/phone/send-code", buildJsonObject { put("phone", phone) }.toString(), serializer())
    }

    suspend fun verifyPhone(phone: String, code: String) {
        saveTokens(post("/auth/phone/verify", buildJsonObject { put("phone", phone); put("code", code) }))
    }

    suspend fun logout() {
        runCatching { postUnit("/auth/logout") }
        clearSession()
    }

    suspend fun logoutAll() {
        runCatching { postUnit("/auth/logout-all") }
        clearSession()
    }

    suspend fun me(): Me = get("/me")

    suspend fun updateMe(displayName: String? = null, notifyPush: Boolean? = null, notifyEmail: Boolean? = null): Me =
        call("PATCH", "/me", buildJsonObject {
            displayName?.let { put("display_name", it) }
            notifyPush?.let { put("notify_push", it) }
            notifyEmail?.let { put("notify_email", it) }
        }.toString(), serializer())

    suspend fun registerDevice() {
        runCatching {
            postUnit("/me/devices", buildJsonObject { put("platform", "android"); put("push_token", "android-" + store.deviceToken) })
        }
    }

    suspend fun stores(q: String? = null): List<Store> = get("/stores" + q("q" to q), auth = false)

    suspend fun catalog(
        q: String?, category: String?, sort: String, minDiscount: Int?, faceMin: Long?, faceMax: Long?, cursor: String?,
    ): CatalogPage = get(
        "/listings" + q(
            "q" to q, "category" to category, "sort" to sort, "min_discount" to minDiscount,
            "face_min" to faceMin, "face_max" to faceMax, "cursor" to cursor, "limit" to 20,
        ),
        auth = false,
    )

    suspend fun listing(id: String): Listing = get("/listings/$id", auth = false)

    suspend fun similar(id: String): List<Listing> = get("/listings/$id/similar", auth = false)

    suspend fun priceHint(storeId: String): PriceHint = get("/stores/$storeId/price-hint")

    suspend fun createListing(
        storeId: String, code: String?, pin: String?, fileKey: String?, faceValue: Long, balance: Long, expiresOn: String, price: Long,
    ): CreateListingResult = post("/listings", buildJsonObject {
        put("store_id", storeId)
        code?.let { put("code", it) }
        pin?.let { put("pin", it) }
        fileKey?.let { put("file_key", it) }
        put("face_value", faceValue); put("balance", balance); put("expires_on", expiresOn); put("price", price)
    })

    suspend fun myListings(): Page<Listing> = get("/me/listings?limit=100")

    suspend fun changePrice(id: String, price: Long): Listing =
        call("PATCH", "/listings/$id", buildJsonObject { put("price", price) }.toString(), serializer())

    suspend fun withdraw(id: String): Listing = post("/listings/$id/withdraw")

    suspend fun acceptBalance(id: String, price: Long): Listing = post("/listings/$id/accept-balance", buildJsonObject { put("price", price) })

    suspend fun upload(purpose: String, contentType: String, bytes: ByteArray): String {
        val ticket = post<UploadTicket>("/uploads", buildJsonObject {
            put("purpose", purpose); put("content_type", contentType); put("size", bytes.size)
        })
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(ticket.uploadUrl).put(bytes.toRequestBody(contentType.toMediaType())).build()
            http.newCall(request).execute().use { r ->
                if (!r.isSuccessful) throw ApiException(r.code, "upload_failed", "Не удалось загрузить файл")
            }
        }
        return ticket.fileKey
    }

    suspend fun createDeal(listingId: String, key: String = UUID.randomUUID().toString()): Deal = post(
        "/deals",
        buildJsonObject { put("listing_id", listingId); put("return_url", "certify://payment-result") },
        headers = mapOf("Idempotency-Key" to key),
    )

    suspend fun deal(id: String): Deal = get("/deals/$id")

    suspend fun myDeals(role: String): Page<Deal> = get("/me/deals?role=$role&limit=100")

    suspend fun code(dealId: String): CodeView = get("/deals/$dealId/code")

    suspend fun confirm(dealId: String): Deal =
        post("/deals/$dealId/confirm", headers = mapOf("Idempotency-Key" to UUID.randomUUID().toString()))

    suspend fun cancel(dealId: String): Deal = post("/deals/$dealId/cancel")

    suspend fun retryPayment(dealId: String): Deal =
        post("/deals/$dealId/pay", buildJsonObject { put("return_url", "certify://payment-result") })

    suspend fun openDispute(dealId: String, reason: String, comment: String, attachments: List<String>): Dispute =
        post("/deals/$dealId/dispute", buildJsonObject {
            put("reason", reason); put("comment", comment)
            putJsonArray("attachment_keys") { attachments.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
        })

    suspend fun dispute(id: String): Dispute = get("/disputes/$id")

    suspend fun sendDisputeMessage(id: String, text: String, attachments: List<String>) {
        call<JsonObject>("POST", "/disputes/$id/messages", buildJsonObject {
            put("text", text)
            putJsonArray("attachment_keys") { attachments.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
        }.toString(), serializer())
    }

    suspend fun review(dealId: String, score: Int, text: String) {
        call<JsonObject>("POST", "/deals/$dealId/review", buildJsonObject { put("score", score); put("text", text) }.toString(), serializer())
    }

    suspend fun user(id: String): PublicUser = get("/users/$id", auth = false)

    suspend fun reviews(userId: String): Page<Review> = get("/users/$userId/reviews?limit=50", auth = false)

    suspend fun notifications(): Page<AppNotification> = get("/me/notifications?limit=100")

    suspend fun readAll() = postUnit("/me/notifications/read-all")

    suspend fun read(id: String) = postUnit("/me/notifications/$id/read")

    suspend fun payoutMethods(): List<PayoutMethod> = call("GET", "/me/payout-methods", null, ListSerializer(PayoutMethod.serializer()))

    suspend fun cardWidget(): WidgetUrl = post("/me/payout-methods/widget", buildJsonObject { put("return_url", "certify://card-bound") })

    suspend fun bindCard(token: String): PayoutMethod = post("/me/payout-methods", buildJsonObject { put("provider_token", token) })

    suspend fun unbindCard(id: String) {
        call<Unit>("DELETE", "/me/payout-methods/$id", null, null)
    }

    suspend fun payouts(): Page<Payout> = get("/me/payouts?limit=50")

    suspend fun referral(): Referral = get("/me/referral")

    suspend fun sessions(): List<SessionInfo> = call("GET", "/me/sessions", null, ListSerializer(SessionInfo.serializer()))
}
