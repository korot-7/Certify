package ru.certify.app.ui

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Duration
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val symbols = DecimalFormatSymbols(Locale("ru")).apply { groupingSeparator = ' ' }
private val money = DecimalFormat("#,##0.##", symbols)

fun rub(kopecks: Long?): String = if (kopecks == null) "—" else money.format(kopecks / 100.0) + " ₽"

private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy")
private val dateTimeFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")

fun parseInstant(value: String?): OffsetDateTime? = value?.let { runCatching { OffsetDateTime.parse(it) }.getOrNull() }

fun date(value: String?): String {
    if (value == null) return "—"
    return runCatching { LocalDate.parse(value.take(10)).format(dateFormat) }.getOrDefault(value)
}

fun dateTime(value: String?): String =
    parseInstant(value)?.atZoneSameInstant(ZoneId.systemDefault())?.format(dateTimeFormat) ?: "—"

fun plural(n: Long, one: String, few: String, many: String): String {
    val m10 = n % 10
    val m100 = n % 100
    return when {
        m10 == 1L && m100 != 11L -> one
        m10 in 2..4 && (m100 < 12 || m100 > 14) -> few
        else -> many
    }
}

fun remaining(until: String?, now: OffsetDateTime = OffsetDateTime.now()): Duration? {
    val end = parseInstant(until) ?: return null
    val d = Duration.between(now, end)
    return if (d.isNegative) Duration.ZERO else d
}

fun timer(d: Duration): String {
    val h = d.toHours()
    val m = d.toMinutes() % 60
    val s = d.seconds % 60
    return if (h > 0) "%d:%02d".format(h, m) else "%d:%02d".format(m, s)
}

fun initials(name: String): String {
    val words = name.split(Regex("[\\s.\\-]+")).filter { it.isNotBlank() }
    return if (words.size >= 2) "${words[0][0]}${words[1][0]}".uppercase() else name.take(2).uppercase()
}

fun rublesToKopecks(text: String): Long? =
    text.replace(" ", "").replace(",", ".").toDoubleOrNull()?.let { Math.round(it * 100) }

val CATEGORIES = linkedMapOf(
    "electronics" to "Электроника",
    "beauty" to "Косметика",
    "sport" to "Спорт",
    "clothes" to "Одежда",
    "home" to "Дом",
    "marketplace" to "Маркетплейсы",
    "kids" to "Детям",
    "other" to "Другое",
)

enum class Tone { Primary, Trust, Warning, Danger, Neutral, Ink }

val DEAL_STATUS = mapOf(
    "reserved" to ("Ожидает оплаты" to Tone.Neutral),
    "paid" to ("Деньги удерживаются" to Tone.Trust),
    "completed" to ("Завершена" to Tone.Ink),
    "disputed" to ("Спор" to Tone.Danger),
    "refunded" to ("Возврат" to Tone.Warning),
    "cancelled" to ("Отменена" to Tone.Neutral),
)

val LISTING_STATUS = mapOf(
    "draft" to ("Нужно решение" to Tone.Warning),
    "on_check" to ("На проверке" to Tone.Primary),
    "active" to ("В каталоге" to Tone.Trust),
    "reserved" to ("Забронирован" to Tone.Neutral),
    "sold" to ("Продан" to Tone.Ink),
    "rejected" to ("Отклонён" to Tone.Danger),
    "withdrawn" to ("Снят" to Tone.Neutral),
    "expired" to ("Истёк" to Tone.Warning),
)

val DISPUTE_STATUS = mapOf(
    "open" to ("Открыт" to Tone.Danger),
    "waiting_seller" to ("Ждём продавца" to Tone.Warning),
    "in_review" to ("На разборе у модератора" to Tone.Primary),
    "resolved" to ("Решён" to Tone.Ink),
)

val DISPUTE_REASONS = linkedMapOf(
    "redeemed" to "Код уже погашен",
    "invalid" to "Код не принимают",
    "lower_balance" to "Остаток меньше заявленного",
    "other" to "Другое",
)

val RESOLUTIONS = mapOf(
    "buyer" to "В пользу покупателя",
    "seller" to "В пользу продавца",
    "partial" to "Частичный возврат",
)

val PAYOUT_STATUS = mapOf(
    "pending" to "Ожидает отправки",
    "sent" to "Отправлена",
    "succeeded" to "Зачислена",
    "failed" to "Не прошла",
)
