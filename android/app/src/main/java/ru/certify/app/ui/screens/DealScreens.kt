package ru.certify.app.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.certify.app.data.ApiException
import ru.certify.app.data.CodeView
import ru.certify.app.data.Deal
import ru.certify.app.data.Dispute
import ru.certify.app.data.Listing
import ru.certify.app.ui.AppState
import ru.certify.app.ui.Badge
import ru.certify.app.ui.Banner
import ru.certify.app.ui.C
import ru.certify.app.ui.Card
import ru.certify.app.ui.Chip
import ru.certify.app.ui.DEAL_STATUS
import ru.certify.app.ui.DISPUTE_REASONS
import ru.certify.app.ui.DISPUTE_STATUS
import ru.certify.app.ui.Divider
import ru.certify.app.ui.EmptyState
import ru.certify.app.ui.ErrorText
import ru.certify.app.ui.Field
import ru.certify.app.ui.LISTING_STATUS
import ru.certify.app.ui.Loading
import ru.certify.app.ui.NumberedSteps
import ru.certify.app.ui.PAYOUT_STATUS
import ru.certify.app.ui.PrimaryButton
import ru.certify.app.ui.RESOLUTIONS
import ru.certify.app.ui.Routes
import ru.certify.app.ui.ScreenHeader
import ru.certify.app.ui.SecondaryButton
import ru.certify.app.ui.StatBox
import ru.certify.app.ui.StoreTile
import ru.certify.app.ui.T
import ru.certify.app.ui.Tone
import ru.certify.app.ui.date
import ru.certify.app.ui.dateTime
import ru.certify.app.ui.remaining
import ru.certify.app.ui.rub
import ru.certify.app.ui.rublesToKopecks
import ru.certify.app.ui.timer
import ru.certify.app.ui.userMessage

@Composable
fun StatusBadge(map: Map<String, Pair<String, Tone>>, status: String) {
    val (label, tone) = map[status] ?: (status to Tone.Neutral)
    Badge(label, tone)
}

@Composable
fun DealsScreen(state: AppState, nav: NavHostController) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var purchases by remember { mutableStateOf<List<Deal>?>(null) }
    var sales by remember { mutableStateOf<List<Deal>?>(null) }
    var listings by remember { mutableStateOf<List<Listing>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }

    LaunchedEffect(tab, version) {
        try {
            when (tab) {
                0 -> purchases = state.api.myDeals("buyer").items
                1 -> sales = state.api.myDeals("seller").items
                else -> listings = state.api.myListings().items
            }
            error = null
        } catch (e: Exception) {
            error = e.userMessage()
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Сделки")
        TabRow(
            selectedTabIndex = tab,
            containerColor = C.Ground,
            contentColor = C.Primary,
            indicator = { TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(it[tab]), color = C.Primary) },
        ) {
            listOf("Покупки", "Продажи", "Объявления").forEachIndexed { i, title ->
                Tab(tab == i, { tab = i }, text = { Text(title, style = T.BodyStrong.copy(color = if (tab == i) C.Primary else C.Ink600)) })
            }
        }
        if (error != null) Column(Modifier.padding(20.dp)) { ErrorText(error) }
        when (tab) {
            0, 1 -> {
                val deals = if (tab == 0) purchases else sales
                when {
                    deals == null -> Loading()
                    deals.isEmpty() -> EmptyState(
                        if (tab == 0) "Покупок пока нет" else "Продаж пока нет",
                        if (tab == 0) "Выберите сертификат в каталоге — деньги будут удерживаться до проверки кода" else "Выставите сертификат — кнопка «Продать» внизу",
                    )
                    else -> LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(deals, key = { it.id }) { d -> DealRow(d) { nav.navigate(Routes.deal(d.id)) } }
                    }
                }
            }
            else -> when {
                listings == null -> Loading()
                listings!!.isEmpty() -> EmptyState("Объявлений нет", "Нажмите «Продать», чтобы выставить сертификат")
                else -> LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(listings!!, key = { it.id }) { l -> MyListingCard(state, l) { version++ } }
                }
            }
        }
    }
}

@Composable
fun DealRow(deal: Deal, onClick: () -> Unit) {
    Card(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StoreTile(deal.listing.store, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("№ ${deal.number} · ${deal.listing.store.name}", style = T.BodyStrong)
                Text("${rub(deal.amount)} · ${dateTime(deal.createdAt)}", style = T.Secondary)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row {
            StatusBadge(DEAL_STATUS, deal.status)
            if (deal.disputeStatus != null && deal.status == "disputed") {
                Spacer(Modifier.width(6.dp))
                StatusBadge(DISPUTE_STATUS, deal.disputeStatus)
            }
        }
    }
}

@Composable
fun MyListingCard(state: AppState, listing: Listing, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf(false) }
    var price by remember { mutableStateOf((listing.price / 100).toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StoreTile(listing.store, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(listing.store.name, style = T.BodyStrong)
                Text("Остаток ${rub(listing.balance)} · до ${date(listing.expiresOn)}", style = T.Secondary)
            }
            Text(rub(listing.price), style = T.Price.copy(fontSize = 18.sp))
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusBadge(LISTING_STATUS, listing.status)
            Spacer(Modifier.weight(1f))
            if (listing.status == "active") Text("${listing.viewsCount} просмотров", style = T.Secondary)
        }
        listing.payoutAmount?.let {
            Spacer(Modifier.height(6.dp))
            Text("Вы получите ${rub(it)} после продажи", style = T.Secondary.copy(color = C.Trust))
        }
        if (listing.status == "rejected" && listing.rejectReason != null) {
            Spacer(Modifier.height(8.dp))
            Banner(Tone.Danger, "Не прошёл проверку", listing.rejectReason, icon = null)
        }
        if (listing.status == "on_check") {
            Spacer(Modifier.height(8.dp))
            Text(
                if (listing.manualCheck) "Проверяет модератор — обычно до 24 часов" else "Проверяем через API магазина — несколько секунд",
                style = T.Secondary,
            )
        }
        if (listing.status == "draft" && listing.apiBalance != null) {
            Spacer(Modifier.height(8.dp))
            Banner(Tone.Warning, "Магазин вернул другой остаток: ${rub(listing.apiBalance)}", "Опубликуйте с этим остатком или снимите объявление", icon = null)
            Spacer(Modifier.height(8.dp))
            PrimaryButton("Опубликовать с остатком ${rub(listing.apiBalance)}", onClick = {
                scope.launch {
                    try { state.api.acceptBalance(listing.id, listing.price * (listing.apiBalance ?: listing.balance) / listing.balance / 100 * 100); onChanged() } catch (e: Exception) { error = e.userMessage() }
                }
            })
        }
        if (listing.status == "active" || listing.status == "draft") {
            Spacer(Modifier.height(8.dp))
            if (editing) {
                Field(price, { price = it.filter { c -> c.isDigit() } }, "Новая цена, ₽", keyboard = KeyboardType.Number)
                Spacer(Modifier.height(8.dp))
                PrimaryButton("Сохранить цену", onClick = {
                    scope.launch {
                        try {
                            state.api.changePrice(listing.id, rublesToKopecks(price) ?: 0)
                            editing = false
                            onChanged()
                        } catch (e: Exception) { error = e.userMessage() }
                    }
                })
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (listing.status == "active") SecondaryButton("Изменить цену", { editing = true }, Modifier.weight(1f))
                    SecondaryButton("Снять", {
                        scope.launch {
                            try { state.api.withdraw(listing.id); onChanged() } catch (e: Exception) { error = e.userMessage() }
                        }
                    }, Modifier.weight(1f), color = C.Danger)
                }
            }
        }
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            ErrorText(error)
        }
    }
}

@Composable
private fun SecureWindow(activity: Activity, enabled: Boolean) {
    DisposableEffect(enabled) {
        if (enabled) activity.window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

@Composable
private fun Ticker(): Long {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    return now
}

@Composable
fun DealScreen(state: AppState, nav: NavHostController, id: String, activity: Activity) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var deal by remember { mutableStateOf<Deal?>(null) }
    var code by remember { mutableStateOf<CodeView?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmAsk by remember { mutableStateOf(false) }
    var version by remember { mutableIntStateOf(0) }
    Ticker()

    LaunchedEffect(id, version) {
        try {
            val d = state.api.deal(id)
            deal = d
            if (d.role == "buyer" && d.status in listOf("paid", "disputed", "completed")) code = state.api.code(id)
        } catch (e: Exception) {
            error = e.userMessage()
        }
    }
    LaunchedEffect(deal?.status) {
        if (deal?.status == "reserved") {
            delay(4000)
            version++
        }
    }

    SecureWindow(activity, code != null)

    Column(Modifier.fillMaxSize()) {
        val d = deal
        ScreenHeader(if (d == null) "Сделка" else "Сделка № ${d.number}", onBack = { nav.popBackStack() }) {
            if (d != null) StatusBadge(DEAL_STATUS, d.status)
        }
        if (d == null) {
            if (error != null) Column(Modifier.padding(20.dp)) { ErrorText(error) } else Loading()
            return@Column
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StoreTile(d.listing.store, 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.listing.store.name, style = T.Subtitle)
                    Text("Номинал ${rub(d.listing.faceValue)} · остаток ${rub(d.listing.balance)}", style = T.Secondary)
                }
            }
            if (d.role == "buyer") BuyerSection(state, nav, d, code, context) { confirmAsk = true }
            else SellerSection(nav, d)
            ErrorText(error)
            Spacer(Modifier.height(8.dp))
        }
        if (d.role == "buyer" && d.status == "reserved") {
            Column(Modifier.background(Color.White).padding(20.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Оплатить ${rub(d.amount)}", onClick = { nav.navigate(Routes.pay(d.id)) })
                SecondaryButton("Отменить бронь", onClick = {
                    scope.launch {
                        try { deal = state.api.cancel(d.id) } catch (e: Exception) { error = e.userMessage() }
                    }
                }, color = C.Danger)
            }
        }
        if (d.role == "buyer" && d.status == "paid") {
            Column(Modifier.background(Color.White).padding(20.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Код сработал", color = C.Trust, loading = busy, onClick = { confirmAsk = true })
                SecondaryButton("Код не сработал — открыть спор", onClick = { nav.navigate(Routes.openDispute(d.id)) }, color = C.Danger)
            }
        }
        if (d.canReview && !d.reviewLeft && d.status in listOf("completed", "refunded")) {
            Column(Modifier.background(Color.White).padding(20.dp, 12.dp)) {
                PrimaryButton("Оставить отзыв", onClick = { nav.navigate(Routes.review(d.id)) })
            }
        }
    }

    if (confirmAsk) {
        AlertDialog(
            onDismissRequest = { confirmAsk = false },
            title = { Text("Код сработал?", style = T.Subtitle) },
            text = { Text("Продавец сразу получит деньги. Открыть спор после подтверждения будет нельзя.", style = T.Secondary) },
            confirmButton = {
                TextButton(onClick = {
                    confirmAsk = false
                    scope.launch {
                        busy = true
                        try { deal = state.api.confirm(id) } catch (e: Exception) { error = e.userMessage() } finally { busy = false }
                    }
                }) { Text("Да, подтверждаю", color = C.Trust) }
            },
            dismissButton = { TextButton(onClick = { confirmAsk = false }) { Text("Отмена", color = C.Ink600) } },
        )
    }
}

@Composable
private fun BuyerSection(state: AppState, nav: NavHostController, d: Deal, code: CodeView?, context: Context, onConfirm: () -> Unit) {
    when (d.status) {
        "reserved" -> {
            val left = remaining(d.reservedUntil)
            Banner(
                Tone.Primary,
                "Сертификат забронирован за вами",
                "Оплатите ${rub(d.amount)} за ${left?.let { timer(it) } ?: "—"} — иначе бронь снимется",
                icon = Icons.Outlined.Lock,
            )
            if (d.payment?.status == "failed") Banner(Tone.Danger, "Банк отклонил оплату", "Попробуйте ещё раз или другой картой", icon = null)
            NumberedSteps(SAFE_DEAL_STEPS)
        }
        "paid" -> {
            val left = remaining(d.confirmDeadline)
            Banner(
                Tone.Trust,
                "${rub(d.amount)} удерживаются до проверки",
                "Продавец получит деньги, когда вы подтвердите код",
                trailing = { Text(left?.let { timer(it) } ?: "", style = T.Price.copy(color = C.Trust, fontSize = 18.sp)) },
            )
            CodeBlock(code, context)
            Card {
                Text("Что сделать сейчас", style = T.Subtitle)
                Spacer(Modifier.height(12.dp))
                NumberedSteps(
                    listOf(
                        "Проверьте баланс на сайте или в магазине ${d.listing.store.name}",
                        "Если всё в порядке — нажмите «Код сработал»",
                        "Если код не принимают — откройте спор, мы вернём деньги после проверки",
                    ),
                )
                Spacer(Modifier.height(8.dp))
                Text("Без ответа через 72 часа сделка завершится автоматически", style = T.Secondary)
            }
        }
        "disputed" -> {
            CodeBlock(code, context)
            Banner(Tone.Danger, "Открыт спор", "Деньги заморожены до решения модератора", icon = null)
            d.disputeId?.let { SecondaryButton("Открыть спор", onClick = { nav.navigate(Routes.dispute(it)) }) }
        }
        "completed" -> {
            CodeBlock(code, context)
            Banner(Tone.Trust, "Сделка завершена", if (d.completionType == "auto") "Завершена автоматически по истечении 72 часов" else "Спасибо за покупку!")
            d.disputeId?.let { SecondaryButton("История спора", onClick = { nav.navigate(Routes.dispute(it)) }) }
        }
        "refunded" -> {
            Banner(Tone.Warning, "Деньги возвращены", "Возврат на карту обычно занимает до 3 рабочих дней", icon = null)
            d.disputeId?.let { SecondaryButton("История спора", onClick = { nav.navigate(Routes.dispute(it)) }) }
        }
        "cancelled" -> Banner(Tone.Neutral, "Бронь снята", "Сертификат вернулся в каталог", icon = null)
    }
    DealFacts(d)
}

@Composable
private fun CodeBlock(code: CodeView?, context: Context) {
    if (code == null) return
    Card {
        Text("КОД СЕРТИФИКАТА", style = T.Caption)
        Spacer(Modifier.height(8.dp))
        if (code.code != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .drawBehind {
                        drawRoundRect(
                            color = C.Primary,
                            style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))),
                            cornerRadius = CornerRadius(12.dp.toPx()),
                        )
                    }
                    .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(code.code, style = T.Body.copy(fontFamily = FontFamily.Monospace, fontSize = 18.sp, letterSpacing = 1.sp), modifier = Modifier.weight(1f))
                IconButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Код сертификата", code.code))
                }) { Icon(Icons.Outlined.ContentCopy, contentDescription = "Скопировать", tint = C.Primary) }
            }
        }
        if (code.pin != null) {
            Spacer(Modifier.height(8.dp))
            Row {
                Text("PIN", style = T.Secondary, modifier = Modifier.weight(1f))
                Text(code.pin, style = T.BodyStrong.copy(fontFamily = FontFamily.Monospace, fontSize = 18.sp))
            }
        }
        if (code.fileUrl != null) {
            Spacer(Modifier.height(8.dp))
            SecondaryButton("Открыть файл сертификата", onClick = {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(code.fileUrl)))
            })
        }
        Spacer(Modifier.height(8.dp))
        Text("Скриншоты экрана с кодом отключены", style = T.Caption.copy(letterSpacing = 0.sp))
    }
}

@Composable
private fun DealFacts(d: Deal) {
    Card {
        Fact("Сумма", rub(d.amount))
        if (d.role == "seller") {
            Fact("Комиссия сервиса", rub(d.commission))
            Fact("Вам к выплате", rub(d.payoutAmount))
        }
        Fact(if (d.role == "buyer") "Продавец" else "Покупатель", d.counterparty?.displayName ?: "—")
        Fact("Создана", dateTime(d.createdAt))
        if (d.codeRevealedAt != null) Fact("Код выдан", dateTime(d.codeRevealedAt))
        if (d.completedAt != null) Fact("Завершена", dateTime(d.completedAt))
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = T.Secondary, modifier = Modifier.weight(1f))
        Text(value, style = T.BodyStrong)
    }
}

@Composable
private fun SellerSection(nav: NavHostController, d: Deal) {
    when (d.status) {
        "reserved" -> Banner(Tone.Neutral, "Покупатель оплачивает", "Бронь до ${dateTime(d.reservedUntil)}", icon = null)
        "paid" -> Banner(Tone.Trust, "Оплата получена и удерживается", "Покупатель проверяет код до ${dateTime(d.confirmDeadline)}. После подтверждения вы получите ${rub(d.payoutAmount)}")
        "disputed" -> {
            Banner(Tone.Danger, "Покупатель открыл спор", "Ответьте с доказательствами, иначе спор будет решён без вас", icon = null)
            d.disputeId?.let { PrimaryButton("Ответить в споре", onClick = { nav.navigate(Routes.dispute(it)) }) }
        }
        "completed" -> Banner(
            Tone.Trust,
            "Сделка завершена",
            "Выплата ${rub(d.payoutAmount)}: ${PAYOUT_STATUS[d.payoutStatus] ?: "готовится"}",
        )
        "refunded" -> Banner(Tone.Warning, "Деньги возвращены покупателю", "По решению спора", icon = null)
        "cancelled" -> Banner(Tone.Neutral, "Бронь отменена", "Сертификат снова в каталоге", icon = null)
    }
    if (d.disputeId != null && d.status != "disputed") SecondaryButton("История спора", onClick = { nav.navigate(Routes.dispute(d.disputeId)) })
    DealFacts(d)
}

@Composable
fun OpenDisputeScreen(state: AppState, nav: NavHostController, dealId: String) {
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf("redeemed") }
    var comment by remember { mutableStateOf("") }
    val photos = rememberPhotoPicker(state, "dispute")
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Открыть спор", onBack = { nav.popBackStack() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Banner(Tone.Primary, "Деньги остаются замороженными", "Мы запросим магазин и рассмотрим спор. Продавцу даётся 48 часов на ответ.")
            Text("Что случилось?", style = T.Subtitle)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DISPUTE_REASONS.forEach { (k, v) -> Chip(v, reason == k) { reason = k } }
            }
            Field(comment, { comment = it }, "Опишите ситуацию", singleLine = false, minLines = 3, placeholder = "Например: на кассе сказали, что код уже использован")
            PhotoAttachments(photos)
            ErrorText(error)
        }
        Column(Modifier.background(Color.White).padding(20.dp, 12.dp)) {
            PrimaryButton("Открыть спор", color = C.Danger, loading = busy, enabled = comment.isNotBlank() && !photos.uploading, onClick = {
                scope.launch {
                    busy = true
                    try {
                        val dispute = state.api.openDispute(dealId, reason, comment.trim(), photos.keys)
                        nav.popBackStack()
                        nav.navigate(Routes.dispute(dispute.id))
                    } catch (e: Exception) {
                        error = e.userMessage()
                    } finally {
                        busy = false
                    }
                }
            })
        }
    }
}

@Composable
fun DisputeScreen(state: AppState, nav: NavHostController, id: String) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var dispute by remember { mutableStateOf<Dispute?>(null) }
    var text by remember { mutableStateOf("") }
    val photos = rememberPhotoPicker(state, "dispute")
    var error by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }

    LaunchedEffect(id, version) {
        try { dispute = state.api.dispute(id) } catch (e: Exception) { error = e.userMessage() }
    }

    Column(Modifier.fillMaxSize()) {
        val d = dispute
        ScreenHeader(if (d == null) "Спор" else "Спор по сделке № ${d.dealNumber}", onBack = { nav.popBackStack() })
        if (d == null) {
            if (error != null) Column(Modifier.padding(20.dp)) { ErrorText(error) } else Loading()
            return@Column
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusBadge(DISPUTE_STATUS, d.status)
                    Spacer(Modifier.width(8.dp))
                    Text(DISPUTE_REASONS[d.reason] ?: d.reason, style = T.Secondary)
                }
            }
            if (d.status == "resolved") item {
                Banner(
                    Tone.Trust,
                    RESOLUTIONS[d.resolution] ?: "Спор решён",
                    listOfNotNull(d.refundAmount?.let { "Возврат ${rub(it)}" }, d.resolutionText).joinToString(" · "),
                )
            } else if (d.status == "waiting_seller") item {
                Banner(Tone.Warning, "Ждём ответа продавца", "до ${dateTime(d.sellerDeadline)}", icon = null)
            }
            d.storeCheckResult?.hintText?.let { hint ->
                item { Banner(Tone.Primary, "Ответ магазина", hint, icon = null) }
            }
            items(d.messages, key = { it.id }) { m ->
                val (bg, align) = when (m.authorRole) {
                    "buyer" -> C.Primary50 to Alignment.Start
                    "seller" -> C.Warning50 to Alignment.End
                    else -> C.Trust50 to Alignment.CenterHorizontally
                }
                Column(Modifier.fillMaxWidth(), horizontalAlignment = align) {
                    Column(Modifier.fillMaxWidth(0.85f).clip(RoundedCornerShape(12.dp)).background(bg).padding(12.dp)) {
                        Text("${m.authorName} · ${dateTime(m.createdAt)}", style = T.Caption.copy(letterSpacing = 0.sp))
                        Spacer(Modifier.height(4.dp))
                        Text(m.text, style = T.Body)
                        m.attachments.forEachIndexed { i, url ->
                            Text(
                                "Вложение ${i + 1}",
                                style = T.BodyStrong.copy(color = C.Primary),
                                modifier = Modifier.padding(top = 4.dp).clickable { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) },
                            )
                        }
                    }
                }
            }
        }
        if (d.status != "resolved") {
            Column(Modifier.background(Color.White).padding(20.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ErrorText(error)
                Field(text, { text = it }, "Сообщение", singleLine = false, minLines = 2)
                PhotoAttachments(photos)
                PrimaryButton("Отправить", enabled = text.isNotBlank() && !photos.uploading, onClick = {
                    scope.launch {
                        try {
                            state.api.sendDisputeMessage(d.id, text.trim(), photos.keys)
                            text = ""
                            photos.clear()
                            version++
                        } catch (e: Exception) {
                            error = e.userMessage()
                        }
                    }
                })
            }
        }
    }
}

@Composable
fun ReviewScreen(state: AppState, nav: NavHostController, dealId: String) {
    val scope = rememberCoroutineScope()
    var score by remember { mutableIntStateOf(5) }
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Отзыв", onBack = { nav.popBackStack() })
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Как прошла сделка?", style = T.Subtitle)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (1..5).forEach { i ->
                    Text(
                        if (i <= score) "★" else "☆",
                        style = T.Display.copy(color = C.Warning, fontSize = 36.sp),
                        modifier = Modifier.clickable { score = i },
                    )
                }
            }
            Field(text, { text = it.take(1000) }, "Комментарий", singleLine = false, minLines = 4)
            Text("Не указывайте телефоны и ссылки — такие отзывы уходят на модерацию", style = T.Secondary)
            ErrorText(error)
            PrimaryButton("Отправить отзыв", onClick = {
                scope.launch {
                    try {
                        state.api.review(dealId, score, text.trim())
                        nav.popBackStack()
                    } catch (e: Exception) {
                        error = if (e is ApiException && e.status == 409) "Вы уже оставили отзыв" else e.userMessage()
                    }
                }
            })
        }
    }
}
