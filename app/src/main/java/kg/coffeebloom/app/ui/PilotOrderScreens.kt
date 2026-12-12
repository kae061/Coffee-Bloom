package kg.coffeebloom.app.ui

import kg.coffeebloom.app.*

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant

@Composable
internal fun PilotOrderLink(title: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        FilledTonalButton(onClick, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            Text(title)
        }
    }
}

@Composable
internal fun PilotOrderScreen(
    client: PilotOrderClient,
    alternative: Boolean,
    cart: List<CartLine>,
    comment: String,
    onBack: () -> Unit,
    onOrdered: (List<CartLine>, String) -> Unit
) {
    var origin by rememberSaveable { mutableStateOf(client.savedOrigin) }
    var input by rememberSaveable { mutableStateOf(origin.orEmpty()) }
    var editing by rememberSaveable { mutableStateOf(origin == null) }
    var record by remember(origin) { mutableStateOf(origin?.let(client::record) ?: PilotRecord()) }
    var catalog by remember(origin) { mutableStateOf<PilotCatalog?>(null) }
    var order by remember(origin) { mutableStateOf<PilotOrder?>(null) }
    var pickup by rememberSaveable(origin) { mutableStateOf<String?>(null) }
    var selectedDay by rememberSaveable(origin) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var trackingUnavailable by remember(origin) { mutableStateOf(false) }
    var attemptAccessLost by remember(origin) { mutableStateOf(false) }
    var confirmDiscard by remember(origin) { mutableStateOf(false) }
    var sandboxPayment by remember(origin) { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val server = origin
    val activeId = record.activeId
    val attempt = record.attempt
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var foreground by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ -> foreground = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(server, editing) {
        sandboxPayment = false
        if (server != null && !editing) {
            sandboxPayment = try {
                client.sandboxPaymentAvailable(server)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
        }
    }

    suspend fun perform(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = pilotErrorMessage(failure)
        } finally {
            busy = false
        }
    }

    suspend fun updateOrder(selected: String, id: String, minutes: Int? = null) {
        try {
            order = client.order(selected, id, minutes)
            trackingUnavailable = false
        } catch (failure: PilotOrderError) {
            if (failure.status == 401 || failure.status == 404) {
                trackingUnavailable = true
                order = null
            }
            throw failure
        }
    }

    LaunchedEffect(server, activeId, editing, foreground) {
        if (server == null || editing || !foreground) return@LaunchedEffect
        if (activeId == null) {
            perform { catalog = client.catalog(server) }
        } else {
            while (true) {
                perform { updateOrder(server, activeId) }
                if (order?.terminal == true || trackingUnavailable) break
                delay(8_000L)
            }
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        if (alternative) AltPageHeader("Заказ в кофейне", onBack)
        else SheetHeader("Заказ в кофейне", onBack)

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item("pilot-connection") {
                if (editing || server == null) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Подключение к пилотной кофейне", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            input, { input = it.take(500) }, Modifier.fillMaxWidth(),
                            label = { Text("Адрес сервера") }, placeholder = { Text("https://coffee.example") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), singleLine = true
                        )
                        Text("Укажите адрес, который вам дала кофейня.", style = MaterialTheme.typography.bodySmall)
                        Button({
                            val parsed = client.parseOrigin(input)
                            if (parsed == null) {
                                error = "Укажите адрес HTTPS без пути и параметров."
                            } else {
                                client.selectOrigin(parsed)
                                input = parsed
                                origin = parsed
                                editing = false
                                error = null
                            }
                        }, enabled = !busy) { Text("Подключиться") }
                        if (server != null) TextButton({ editing = false; error = null }) { Text("Отмена") }
                    }
                } else {
                    Column {
                        Text(server, style = MaterialTheme.typography.bodySmall)
                        TextButton({ editing = true; input = server; error = null }, enabled = !busy) {
                            Text("Изменить адрес")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton({ context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$server/group"))) }) {
                                Text("Общий заказ")
                            }
                            TextButton({ context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$server/gift"))) }) {
                                Text("Подарки")
                            }
                        }
                    }
                }
            }
            error?.let { message ->
                item("pilot-error") { Text(message, color = MaterialTheme.colorScheme.error) }
            }
            if (!editing && server != null) {
                item("pilot-provider-actions") {
                    key(server) {
                        PilotFirebaseActions(
                            onIdToken = { token ->
                                client.exchangeFirebase(server, token)
                                attemptAccessLost = false
                                if (activeId != null) perform { updateOrder(server, activeId) }
                            },
                            onPushToken = { token -> client.registerPush(server, token) },
                            onWallet = { client.walletUrl(server) },
                            onBalance = { client.loyaltyPoints(server) }
                        )
                    }
                }
                if (activeId != null) {
                    order?.let { current ->
                        item("pilot-status") { PilotOrderSummary(current) }
                        items(current.lines) { line ->
                            Text("${line.name} · ${line.quantity} шт.")
                            if (line.modifiers.isNotEmpty()) Text(line.modifiers.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    item("pilot-order-actions") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (order == null && busy) CircularProgressIndicator(Modifier.size(24.dp))
                            if (!trackingUnavailable && order?.terminal != true) {
                                OutlinedButton({ scope.launch { perform { updateOrder(server, activeId) } } },
                                    enabled = !busy) { Text("Обновить статус") }
                            }
                            if (order?.acceptsArrival == true) {
                                OutlinedButton({ scope.launch { perform { updateOrder(server, activeId, 10) } } },
                                    enabled = !busy) { Text("Буду через 10 минут") }
                            }
                            if (sandboxPayment && order?.status == "pending" &&
                                (order?.paymentState == null || order?.paymentState == "awaiting")) {
                                OutlinedButton({ scope.launch {
                                    perform {
                                        val url = client.openSandboxPayment(server, activeId)
                                        updateOrder(server, activeId)
                                        if (url != null) {
                                            val uri = Uri.parse(url)
                                            val host = uri.host.orEmpty().lowercase()
                                            require(uri.scheme == "https" && uri.userInfo == null &&
                                                (host == "freedompay.kg" || host.endsWith(".freedompay.kg")))
                                            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                        }
                                    }
                                } }, enabled = !busy) { Text("Тестовая оплата Freedom Pay") }
                            }
                            if (order?.terminal == true || trackingUnavailable) {
                                TextButton({
                                    scope.launch {
                                        perform {
                                            client.closeTracking(server, activeId)
                                            record = client.record(server)
                                            order = null
                                        }
                                    }
                                }, enabled = !busy) {
                                    Text(if (trackingUnavailable) "Убрать из отслеживания" else "Готово")
                                }
                            }
                        }
                    }
                } else if (attempt != null) {
                    item("pilot-retry") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Результат отправки заказа пока неизвестен.")
                            Text("Самовывоз · ${pilotLocalTime(attempt.pickupAt)?.toInstant()?.toEpochMilli()?.let(::shopDateTime).orEmpty()}")
                            Text("Повторная отправка проверит исходный заказ с тем же ключом.",
                                style = MaterialTheme.typography.bodySmall)
                            Button({
                                scope.launch {
                                    perform {
                                        try {
                                            val (placed, matchesCart) = client.submit(server, cart, comment, null)
                                            order = placed
                                            if (matchesCart) onOrdered(cart, comment)
                                        } catch (failure: PilotOrderError) {
                                            if (failure.status == 401) attemptAccessLost = true
                                            throw failure
                                        } finally {
                                            record = client.record(server)
                                        }
                                    }
                                }
                            }, enabled = !busy) { Text("Проверить отправку") }
                            if (attemptAccessLost) {
                                TextButton({ confirmDiscard = true }, enabled = !busy) { Text("Убрать попытку с устройства") }
                            }
                        }
                    }
                } else if (cart.isEmpty()) {
                    item("pilot-empty") { Text("Добавьте позиции в корзину, чтобы оформить самовывоз.") }
                } else {
                    val snapshot = catalog
                    item("pilot-availability") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Наличие в кофейне", style = MaterialTheme.typography.titleMedium)
                            TextButton({ scope.launch { perform { catalog = client.catalog(server) } } },
                                enabled = !busy) { Text("Обновить меню и время") }
                            if (snapshot == null && busy) CircularProgressIndicator(Modifier.size(24.dp))
                        }
                    }
                    if (snapshot != null) {
                        items(cart, key = CartLine::key) { line ->
                            val menuItem = snapshot.menu[line.productId]
                            val title = menuItem?.name ?: productById[line.productId]?.name.orEmpty()
                            Text("$title · ${line.quantity} шт.")
                            when {
                                menuItem?.available != true -> Text("Позиция недоступна", color = MaterialTheme.colorScheme.error)
                                !menuItem.accepts(line) -> Text("Выбранные настройки недоступны", color = MaterialTheme.colorScheme.error)
                                else -> {
                                    if (productById[line.productId]?.isDrink == true) Text(line.summary,
                                        style = MaterialTheme.typography.bodySmall)
                                    Text(pilotMoney(menuItem.linePrice(line)))
                                }
                            }
                        }
                        val openSlots = snapshot.slots.filter { it.remaining > 0 }
                        val days = openSlots.groupBy { pilotLocalTime(it.pickupAt)?.toLocalDate()?.toString().orEmpty() }
                        val day = selectedDay?.takeIf(days::containsKey) ?: days.keys.firstOrNull()
                        val slot = openSlots.firstOrNull { it.pickupAt == pickup }
                        item("pilot-slots") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Время самовывоза", style = MaterialTheme.typography.titleMedium)
                                if (days.isEmpty()) Text("Свободных слотов пока нет.")
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    days.forEach { (date, slots) ->
                                        FilterChip(day == date, { selectedDay = date; pickup = null }, label = {
                                            val dateTime = pilotLocalTime(slots.first().pickupAt)
                                            Text(dateTime?.let { "${it.dayOfMonth}.${it.monthValue.toString().padStart(2, '0')}" }.orEmpty())
                                        })
                                    }
                                }
                                if (day != null) {
                                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(days.getValue(day), key = PilotSlot::pickupAt) { candidate ->
                                            FilterChip(pickup == candidate.pickupAt, { pickup = candidate.pickupAt },
                                                label = { Text("${pilotSlotTime(candidate.pickupAt)} · ${candidate.remaining} места") })
                                        }
                                    }
                                }
                            }
                        }
                        val available = cart.size <= 30 && cart.all { line ->
                            snapshot.menu[line.productId]?.let { it.available && it.accepts(line) } == true
                        }
                        item("pilot-place") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (cart.size > 30) Text("Доступно до 30 позиций на заказ.", color = MaterialTheme.colorScheme.error)
                                Text("Оплата при получении")
                                if (available) Text("Итого · ${pilotMoney(cart.sumOf { snapshot.menu.getValue(it.productId).linePrice(it) })}")
                                Button({
                                    scope.launch {
                                        perform {
                                            try {
                                                val (placed, matchesCart) = client.submit(server, cart, comment, slot?.pickupAt)
                                                order = placed
                                                if (matchesCart) onOrdered(cart, comment)
                                            } catch (failure: PilotOrderError) {
                                                if (failure.status == 409 || failure.status == 422) catalog = null
                                                throw failure
                                            } finally {
                                                record = client.record(server)
                                            }
                                        }
                                    }
                                }, enabled = !busy && available && slot != null, modifier = Modifier.fillMaxWidth()) {
                                    Text("Отправить заказ в кофейню")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (confirmDiscard && server != null && attempt != null) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Убрать попытку с устройства?") },
            text = { Text("Заказ мог попасть на стойку. Уточните это у бариста перед повторным заказом.") },
            confirmButton = {
                TextButton({
                    confirmDiscard = false
                    scope.launch {
                        perform {
                            client.discardAttempt(server, attempt.key)
                            record = client.record(server)
                            attemptAccessLost = false
                        }
                    }
                }) { Text("Убрать попытку") }
            },
            dismissButton = { TextButton({ confirmDiscard = false }) { Text("Назад") } }
        )
    }
}

@Composable
private fun PilotOrderSummary(order: PilotOrder) {
    val now by rememberClock(1_000L)
    val code = order.pickupCode?.takeIf {
        order.status == "ready" && order.pickupCodeExpiresAt?.let { date ->
            runCatching { Instant.parse(date).toEpochMilli() > now }.getOrDefault(false)
        } == true
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        order.paymentState?.let { state ->
            Text(when (state) {
                "paid" -> "Тестовая оплата подтверждена"
                "awaiting" -> "Ожидаем тестовую оплату"
                "failed" -> "Тестовая оплата отклонена"
                else -> "Тестовая оплата проверяется"
            }, style = MaterialTheme.typography.bodySmall)
        }
        Text(
            when (order.status) {
                "pending" -> "Ожидает подтверждения"
                "accepted" -> "Кофейня приняла заказ"
                "preparing" -> "Заказ готовится"
                "ready" -> "Заказ готов"
                "issued" -> "Заказ выдан"
                "rejected" -> "Кофейня отклонила заказ"
                "cancelled" -> "Заказ отменён"
                else -> "Статус уточняется"
            },
            style = MaterialTheme.typography.titleLarge
        )
        Text("Заказ №${order.id.take(6).uppercase()}")
        Text("Самовывоз · ${pilotLocalTime(order.pickupAt)?.toInstant()?.toEpochMilli()?.let(::shopDateTime).orEmpty()}")
        Text("${pilotMoney(order.total)} · оплата при получении")
        order.arrivalMinutes?.let { Text("Кофейне передано: будете через $it мин.") }
        if (code != null) {
            QrImage(code, "QR для выдачи заказа", Modifier.size(160.dp).align(Alignment.CenterHorizontally))
            Text("Код выдачи: $code", fontWeight = FontWeight.Bold)
        } else if (order.status == "ready") {
            Text("Код выдачи недоступен. Обновите заказ или обратитесь к бариста.")
        }
    }
}

private fun pilotLocalTime(value: String) = runCatching { Instant.parse(value).atZone(shopZone) }.getOrNull()
private fun pilotSlotTime(value: String) = pilotLocalTime(value)?.toInstant()?.toEpochMilli()?.let(::shopTime).orEmpty()

private fun pilotMoney(minor: Int): String =
    if (minor % 100 == 0) "${minor / 100} сом" else "${minor / 100},${(minor % 100).toString().padStart(2, '0')} сом"

private fun pilotErrorMessage(error: Exception): String {
    if (error !is PilotOrderError) return "Сервер недоступен или вернул неожиданный ответ. Попробуйте снова."
    return when (error.detail) {
        "slot_full", "slot_unavailable" -> "Время больше недоступно. Обновите список слотов."
        "product_unavailable" -> "Наличие изменилось. Обновите меню и проверьте корзину."
        "unsupported_drink_options" -> "Кофейня не поддерживает выбранные настройки напитка."
        "order_not_active" -> "Заказ завершён. Обновите его статус."
        "firebase_session_expired" -> "Подтвердите номер телефона снова, чтобы продолжить."
        else -> when (error.status) {
            401 -> "Доступ к заказу истёк. Если заказ ещё нужен, уточните его статус в кофейне."
            404 -> "Заказ недоступен на этом сервере."
            422 -> "Кофейня не смогла принять параметры заказа. Проверьте корзину и время."
            else -> "Кофейня не ответила. Попробуйте снова."
        }
    }
}
