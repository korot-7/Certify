package ru.certify.app.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.certify.app.data.ApiException
import ru.certify.app.data.CreateListingResult
import ru.certify.app.data.Listing
import ru.certify.app.data.PriceHint
import ru.certify.app.data.Store
import ru.certify.app.ui.AppState
import ru.certify.app.ui.Banner
import ru.certify.app.ui.C
import ru.certify.app.ui.CATEGORIES
import ru.certify.app.ui.Card
import ru.certify.app.ui.Chip
import ru.certify.app.ui.Divider
import ru.certify.app.ui.ErrorText
import ru.certify.app.ui.Field
import ru.certify.app.ui.Loading
import ru.certify.app.ui.PrimaryButton
import ru.certify.app.ui.Routes
import ru.certify.app.ui.ScreenHeader
import ru.certify.app.ui.SecondaryButton
import ru.certify.app.ui.StoreTile
import ru.certify.app.ui.T
import ru.certify.app.ui.Tone
import ru.certify.app.ui.date
import ru.certify.app.ui.openTab
import ru.certify.app.ui.rub
import ru.certify.app.ui.rublesToKopecks
import ru.certify.app.ui.userMessage
import java.time.LocalDate
import kotlin.math.roundToLong

@Composable
fun SellScreen(state: AppState, nav: NavHostController) {
    val me by state.me.collectAsState()
    var step by remember { mutableIntStateOf(1) }
    var store by remember { mutableStateOf<Store?>(null) }
    var code by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var faceValue by remember { mutableStateOf("") }
    var balance by remember { mutableStateOf("") }
    var expires by remember { mutableStateOf<LocalDate?>(null) }
    var price by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<CreateListingResult?>(null) }
    val photos = rememberPhotoPicker(state, "certificate")

    if (me != null && !me!!.phoneVerified) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader("Продажа", onBack = { nav.popBackStack() })
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Banner(Tone.Warning, "Подтвердите телефон", "Продавать и покупать можно только с подтверждённым номером", icon = null)
                PrimaryButton("Подтвердить телефон", onClick = { nav.navigate(Routes.PHONE) })
            }
        }
        return
    }

    result?.let {
        SellResult(state, nav, it)
        return
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenHeader("Продажа", onBack = { if (step > 1) step-- else nav.popBackStack() }) {
            Text("Шаг $step из 3", style = T.Secondary)
        }
        Row(Modifier.padding(horizontal = 20.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..3).forEach { i ->
                Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (i <= step) C.Primary else C.Line))
            }
        }
        Spacer(Modifier.height(16.dp))
        when (step) {
            1 -> StorePickStep(state) { store = it; step = 2 }
            2 -> DetailsStep(
                store!!, code, { code = it }, pin, { pin = it }, faceValue, { faceValue = it; if (balance.isEmpty() || balance == faceValue.dropLast(1)) balance = it },
                balance, { balance = it }, expires, { expires = it }, photos,
            ) {
                if (price.isEmpty()) price = ((rublesToKopecks(balance) ?: 0) * 0.85 / 100).roundToLong().toString()
                step = 3
            }
            3 -> PriceStep(state, nav, store!!, rublesToKopecks(faceValue) ?: 0, rublesToKopecks(balance) ?: 0, price, { price = it }) { onError ->
                try {
                    result = state.api.createListing(
                        store!!.id,
                        code.trim().ifBlank { null },
                        pin.trim().ifBlank { null },
                        photos.keys.firstOrNull(),
                        rublesToKopecks(faceValue) ?: 0,
                        rublesToKopecks(balance) ?: 0,
                        expires.toString(),
                        rublesToKopecks(price) ?: 0,
                    )
                } catch (e: ApiException) {
                    if (e.code == "phone_not_verified") nav.navigate(Routes.PHONE)
                    if (e.code in listOf("duplicate_code", "code_format", "code_required", "pin_required")) step = 2
                    onError(e.message)
                } catch (e: Exception) {
                    onError(e.userMessage())
                }
            }
        }
    }
}

@Composable
private fun StorePickStep(state: AppState, onPick: (Store) -> Unit) {
    var query by remember { mutableStateOf("") }
    var stores by remember { mutableStateOf<List<Store>?>(null) }
    LaunchedEffect(query) {
        delay(250)
        stores = runCatching { state.api.stores(query.trim().ifBlank { null }) }.getOrDefault(emptyList())
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Text("Какой сертификат продаём?", style = T.Screen)
        Spacer(Modifier.height(12.dp))
        Field(query, { query = it }, "Магазин", placeholder = "Например, Ozon")
        Spacer(Modifier.height(12.dp))
        val list = stores
        if (list == null) Loading() else Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            list.forEach { s ->
                Card(onClick = { onPick(s) }, padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StoreTile(s, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.name, style = T.BodyStrong)
                            Text(
                                (CATEGORIES[s.category] ?: "") + if (s.autoVerification) " · проверка за секунды" else " · проверка модератором",
                                style = T.Secondary,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun DetailsStep(
    store: Store,
    code: String, onCode: (String) -> Unit,
    pin: String, onPin: (String) -> Unit,
    faceValue: String, onFace: (String) -> Unit,
    balance: String, onBalance: (String) -> Unit,
    expires: LocalDate?, onExpires: (LocalDate) -> Unit,
    photos: PhotoState,
    onNext: () -> Unit,
) {
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StoreTile(store, 40.dp)
                Spacer(Modifier.width(12.dp))
                Text("Сертификат ${store.name}", style = T.Screen)
            }
            Field(code, { onCode(it.uppercase()) }, "Код сертификата", placeholder = if (store.name == "М.Видео") "MV-0000-0000-0000" else "Как на сертификате")
            if (store.hasPin) Field(pin, { onPin(it.filter(Char::isDigit).take(8)) }, "PIN-код", keyboard = KeyboardType.NumberPassword)
            Text("Или загрузите фото/скан сертификата, если кода нет", style = T.Secondary)
            PhotoAttachments(photos, "Загрузить фото сертификата")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field(faceValue, { onFace(it.filter(Char::isDigit).take(6)) }, "Номинал, ₽", Modifier.weight(1f), keyboard = KeyboardType.Number)
                Field(balance, { onBalance(it.filter(Char::isDigit).take(6)) }, "Остаток, ₽", Modifier.weight(1f), keyboard = KeyboardType.Number)
            }
            Column {
                Text("Действует до", style = T.Secondary.copy(color = C.Ink900))
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).clickable {
                        val initial = expires ?: LocalDate.now().plusMonths(6)
                        DatePickerDialog(context, { _, y, m, d -> onExpires(LocalDate.of(y, m + 1, d)) }, initial.year, initial.monthValue - 1, initial.dayOfMonth).apply {
                            datePicker.minDate = System.currentTimeMillis()
                        }.show()
                    }.padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) { Text(expires?.let { date(it.toString()) } ?: "Выберите дату", style = T.Body.copy(color = if (expires == null) C.Ink500 else C.Ink900)) }
            }
            Text("Номинал от 500 до 50 000 ₽, до окончания срока — не меньше 7 дней", style = T.Secondary)
            ErrorText(error)
        }
        Column(Modifier.background(Color.White).padding(20.dp, 12.dp)) {
            PrimaryButton("Дальше", enabled = !photos.uploading, onClick = {
                val face = rublesToKopecks(faceValue) ?: 0
                val bal = rublesToKopecks(balance) ?: 0
                error = when {
                    code.isBlank() && photos.keys.isEmpty() -> "Укажите код или загрузите фото сертификата"
                    store.hasPin && code.isNotBlank() && pin.isBlank() -> "Для ${store.name} нужен PIN"
                    face <= 0 -> "Укажите номинал"
                    bal <= 0 || bal > face -> "Остаток должен быть больше нуля и не больше номинала"
                    expires == null -> "Укажите срок действия"
                    expires!!.isBefore(LocalDate.now().plusDays(7)) -> "До окончания срока должно быть не меньше 7 дней"
                    else -> null
                }
                if (error == null) onNext()
            })
        }
    }
}

@Composable
private fun PriceStep(
    state: AppState,
    nav: NavHostController,
    store: Store,
    face: Long,
    balance: Long,
    price: String,
    onPrice: (String) -> Unit,
    submit: suspend ((String) -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val me by state.me.collectAsState()
    var hint by remember { mutableStateOf<PriceHint?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(store.id) { hint = runCatching { state.api.priceHint(store.id) }.getOrNull() }
    LaunchedEffect(Unit) { state.loadMe() }

    val priceK = rublesToKopecks(price) ?: 0
    val rate = if ((me?.commissionDiscounts ?: 0) > 0) 0.05 else 0.10
    val commission = (priceK * rate / 100.0).roundToLong() * 100
    val payout = priceK - commission

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("За сколько продаём?", style = T.Screen)
            Text("Сертификат ${store.name} · остаток ${rub(balance)}", style = T.Secondary)
            Field(price, { onPrice(it.filter(Char::isDigit).take(6)) }, "Цена, ₽", keyboard = KeyboardType.Number)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(10, 15, 20).forEach { p ->
                    val value = (balance * (100 - p) / 100.0 / 100).roundToLong().toString()
                    Chip("−$p%", price == value) { onPrice(value) }
                }
            }
            hint?.medianDiscountPercent?.let {
                Banner(
                    Tone.Primary,
                    "Похожие продаются со скидкой около ${it.roundToLong()}%",
                    hint?.medianDaysToSell?.let { d -> "Обычно уходят за ${d.roundToLong().coerceAtLeast(1)} дн. · ${hint?.salesCount} продаж за 90 дней" },
                    icon = null,
                )
            }
            Card {
                Row { Text("Цена продажи", style = T.Secondary, modifier = Modifier.weight(1f)); Text(rub(priceK), style = T.BodyStrong) }
                Spacer(Modifier.height(8.dp))
                Row {
                    Text("Комиссия Certify ${(rate * 100).roundToLong()}%", style = T.Secondary, modifier = Modifier.weight(1f))
                    Text("−${rub(commission)}", style = T.BodyStrong)
                }
                Spacer(Modifier.height(12.dp))
                Divider()
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Вы получите", style = T.BodyStrong, modifier = Modifier.weight(1f))
                    Text(rub(payout), style = T.Price.copy(color = C.Trust))
                }
                Spacer(Modifier.height(8.dp))
                if (me?.payoutCardMask != null) {
                    Text("На карту ${me!!.payoutCardMask}", style = T.Secondary)
                } else {
                    Text("Карта для выплат не привязана — деньги будут ждать, пока вы её не добавите", style = T.Secondary)
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton("Привязать карту", onClick = { nav.navigate(Routes.CARD) })
                }
            }
            Text("Цена — от 50% до 100% остатка. Деньги придут после того, как покупатель подтвердит код", style = T.Secondary)
            ErrorText(error)
        }
        Column(Modifier.background(Color.White).padding(20.dp, 12.dp)) {
            PrimaryButton("Отправить на проверку", loading = busy, onClick = {
                error = when {
                    priceK <= 0 -> "Укажите цену"
                    priceK > balance -> "Цена не может быть выше остатка"
                    priceK * 2 < balance -> "Цена не может быть ниже 50% остатка"
                    else -> null
                }
                if (error != null) return@PrimaryButton
                scope.launch {
                    busy = true
                    submit { error = it }
                    busy = false
                }
            })
            if (face != balance) Text("Номинал ${rub(face)}", style = T.Caption, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun SellResult(state: AppState, nav: NavHostController, result: CreateListingResult) {
    var listing by remember { mutableStateOf<Listing?>(null) }
    LaunchedEffect(result.id) {
        repeat(15) {
            listing = runCatching { state.api.myListings().items.firstOrNull { it.id == result.id } }.getOrNull()
            if (listing?.status != "on_check" || listing?.manualCheck == true) return@LaunchedEffect
            delay(1500)
        }
    }
    val l = listing
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Продажа")
        Column(Modifier.weight(1f).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when {
                l == null || (l.status == "on_check" && !l.manualCheck) -> {
                    Banner(Tone.Primary, "Проверяем сертификат через магазин", "Обычно это занимает несколько секунд", icon = null)
                    Loading()
                }
                l.status == "on_check" -> Banner(Tone.Primary, "Сертификат на проверке у модератора", "Проверка занимает до 24 часов. Мы пришлём уведомление", icon = null)
                l.status == "active" -> Banner(Tone.Trust, "Сертификат в каталоге!", "Проверено через магазин. Вы получите ${rub(l.payoutAmount)} после продажи")
                l.status == "draft" -> {
                    Banner(Tone.Warning, "Магазин вернул остаток ${rub(l.apiBalance)}", "Вы указали ${rub(l.balance)}. Опубликуйте с остатком магазина в разделе «Сделки → Объявления»", icon = null)
                }
                l.status == "rejected" -> Banner(Tone.Danger, "Сертификат не прошёл проверку", l.rejectReason, icon = null)
                else -> Banner(Tone.Neutral, "Статус: ${l.status}", null, icon = null)
            }
        }
        Column(Modifier.background(Color.White).padding(20.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton("Мои объявления", onClick = { nav.popBackStack(); nav.openTab(Routes.DEALS) })
            SecondaryButton("В каталог", onClick = { nav.popBackStack() })
        }
    }
}
