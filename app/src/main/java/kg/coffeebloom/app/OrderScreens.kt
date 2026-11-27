package kg.coffeebloom.app

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.util.Locale

@Composable
internal fun rememberClock(intervalMillis: Long): State<Long> =
    produceState(System.currentTimeMillis(), intervalMillis) {
        while (true) {
            value = System.currentTimeMillis()
            delay(intervalMillis)
        }
    }

@Composable
internal fun SlotPicker(
    pickup: Long?,
    onChange: (Long?) -> Unit,
    step: Int,
    lead: Int,
    beforeClose: Int
) {
    val now by rememberClock(15_000)
    val today = Instant.ofEpochMilli(now).atZone(shopZone).toLocalDate()
    var selectedDay by rememberSaveable { mutableStateOf(today.toString()) }
    val day = maxOf(today, LocalDate.parse(selectedDay))
    val slots = remember(day, now, step, lead, beforeClose) { serviceSlots(day, now, step, lead, beforeClose) }
    LaunchedEffect(pickup, slots) {
        if (pickup != null && pickup !in slots) onChange(null)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OptionChip("Сегодня", day == today) { selectedDay = today.toString(); onChange(null) }
            val tomorrow = today.plusDays(1)
            OptionChip("Завтра", day == tomorrow) { selectedDay = tomorrow.toString(); onChange(null) }
        }
        if (slots.isEmpty()) Quiet("На выбранный день свободного времени уже нет.")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(slots, key = { it }) { time -> OptionChip(shopTime(time), pickup == time) { onChange(time) } }
        }
    }
}

@Composable
internal fun CartScreen(customer: Customer, onMenu: () -> Unit, onAdjust: (String, Int) -> Unit, onCheckout: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        PageHeader("Корзина")
        if (customer.cart.isEmpty()) {
            PageList {
                item {
                    Panel {
                        Heading("Корзина пуста")
                        Quiet(customer.table?.let { "Добавьте напиток или десерт для стола №$it." }
                            ?: "Выберите напиток или десерт из меню.")
                        PrimaryButton("Открыть меню", Modifier.fillMaxWidth(), onClick = onMenu)
                    }
                }
            }
        } else {
            PageList(Modifier.weight(1f)) {
                item {
                    Heading(customer.table?.let { "К столу №$it" } ?: "Ваш заказ")
                }
                items(customer.cart, key = CartLine::key) { line ->
                    Panel {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Photo(line.productId, Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)))
                            Column(Modifier.weight(1f)) {
                                Text(line.product.name, fontWeight = FontWeight.Bold)
                                Quiet(line.summary)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            Quantity(line.quantity, { quantity -> onAdjust(line.key, quantity - line.quantity) }, removable = true)
                            Text(som(line.price), color = Clay, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            HorizontalDivider(color = Line)
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Quiet("Итого")
                    Text(som(customer.cart.sumOf(CartLine::price)), fontWeight = FontWeight.Bold)
                }
                PrimaryButton("Оформить заказ", Modifier.weight(1f), onClick = onCheckout)
            }
        }
    }
}

@Composable
internal fun CheckoutScreen(
    customer: Customer, onBack: () -> Unit, onLink: () -> Unit,
    onPlace: (Long?, Payment, Boolean, Boolean) -> Unit
) {
    var pickup by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedPayment by rememberSaveable { mutableStateOf(Payment.AtCafe) }
    var cup by rememberSaveable { mutableStateOf(false) }
    var points by rememberSaveable { mutableStateOf(false) }
    val payment = if (customer.demoCard) selectedPayment else Payment.AtCafe
    val quote = customer.quote(cup, points)
    val eligible = customer.cups > 0 && customer.cart.any { it.product.category == Category.Coffee }
    Column(Modifier.fillMaxSize()) {
        PageHeader("Оформление", onBack)
        PageList(Modifier.weight(1f)) {
            item {
                Heading(customer.table?.let { "Дозаказ к столу №$it" } ?: "Ко скольки приготовить?")
            }
            item {
                Panel {
                    if (customer.table == null) {
                        SectionTitle("Время самовывоза")
                        SlotPicker(pickup, { pickup = it }, step = 5, lead = 5, beforeClose = 0)
                        pickup?.let { LabelValue("Выбрано", shopDateTime(it)) }
                    } else {
                        SectionTitle("Подача к столику")
                        Quiet("Ориентировочное время приготовления — 5 минут.")
                    }
                }
            }
            item {
                Panel {
                    SectionTitle("Способ оплаты")
                    PaymentRow(Payment.AtCafe, payment == Payment.AtCafe) { selectedPayment = it }
                    if (customer.demoCard) {
                        PaymentRow(Payment.DemoCard, payment == Payment.DemoCard) { selectedPayment = it }
                        if (payment == Payment.DemoCard) Quiet("Демо-оплата без списания денег.")
                    } else {
                        TextButton(onLink) { Text("Добавить демо-карту") }
                    }
                }
            }
            if (eligible || customer.points > 0) {
                item {
                    Panel {
                        SectionTitle("Бонусы и абонемент")
                        if (eligible) ToggleRow("Использовать чашку · доступно " + customer.cups, cup) { cup = it }
                        if (customer.points > 0) ToggleRow("Списать баллы · доступно " + customer.points, points) { points = it }
                    }
                }
            }
            item {
                Panel {
                    LabelValue("Товары", som(quote.subtotal))
                    if (quote.cupDiscount > 0) LabelValue("По абонементу", "−" + som(quote.cupDiscount))
                    if (quote.points > 0) LabelValue("Списано баллов", "−" + som(quote.points))
                    LabelValue("Итого", som(quote.total), emphasize = true)
                    if (quote.earned > 0) Quiet("После получения начислим " + quote.earned + " баллов.")
                }
            }
        }
        HorizontalDivider(color = Line)
        PrimaryButton(
            if (payment == Payment.DemoCard && quote.total > 0) "Демо-оплата · " + som(quote.total) else "Подтвердить заказ",
            Modifier.fillMaxWidth().padding(16.dp), customer.cart.isNotEmpty() && (pickup != null || customer.table != null)
        ) { onPlace(pickup, payment, cup, points) }
    }
}

@Composable
private fun PaymentRow(payment: Payment, selected: Boolean, onSelect: (Payment) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onSelect(payment) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected, { onSelect(payment) })
        Text(payment.title)
    }
}

@Composable
private fun ToggleRow(label: String, selected: Boolean, onCheck: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(selected, onCheck)
        Text(label, Modifier.weight(1f))
    }
}

private fun Order.status(now: Long): String = when {
    completed -> "Получен"
    isReady(now) -> "Готов"
    now >= readyAt - 5 * 60_000L -> "Готовится"
    else -> "Запланирован"
}

@Composable
internal fun OrdersScreen(orders: List<Order>, onOrder: (Order) -> Unit, onMenu: () -> Unit) {
    val now by rememberClock(30_000)
    Column(Modifier.fillMaxSize()) {
        PageHeader("Заказы")
        PageList {
            item { Heading("Мои заказы") }
            if (orders.isEmpty()) {
                item {
                    Panel {
                        Quiet("Здесь появятся предзаказы, статусы и история.")
                        PrimaryButton("Выбрать из меню", Modifier.fillMaxWidth(), onClick = onMenu)
                    }
                }
            }
            items(orders, key = Order::id) { order ->
                ActionRow("#" + order.number + " · " + order.status(now),
                    shopDateTime(order.readyAt) + " · " + som(order.total)) { onOrder(order) }
            }
        }
    }
}

@Composable
internal fun OrderScreen(
    order: Order, onBack: () -> Unit, onComplete: () -> Unit, onRepeat: () -> Unit,
    hasCard: Boolean, onLinkCard: () -> Unit, onTip: (Int) -> Unit, onSimulateReady: () -> Unit
) {
    var tip by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        PageHeader("Заказы", onBack)
        PageList {
            item { Heading("Заказ #" + order.number) }
            item { OrderProgress(order, onComplete, onSimulateReady) }
            item {
                Panel {
                    SectionTitle("Состав заказа")
                    order.lines.forEach { line ->
                        LabelValue(line.product.name + " ×" + line.quantity, som(line.price))
                        Quiet(line.summary)
                    }
                    HorizontalDivider(color = Line)
                    LabelValue(if (order.payment == Payment.DemoCard && order.total > 0) "Демо-оплата" else "Итого",
                        som(order.total), emphasize = true)
                    if (order.completed && order.earnedPoints > 0) Quiet("Начислено баллов · " + order.earnedPoints)
                }
            }
            if (order.completed) {
                item {
                    Panel {
                        if (order.tip > 0) {
                            LabelValue("Демо-чаевые бариста", som(order.tip))
                        } else {
                            SectionTitle("Чаевые бариста")
                            if (hasCard) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(50, 100, 150).forEach { amount ->
                                        OptionChip(amount.toString(), tip == amount) { tip = amount }
                                    }
                                }
                                PrimaryButton("Оставить демо-чаевые", Modifier.fillMaxWidth(), tip > 0) { onTip(tip) }
                            } else {
                                TextButton(onLinkCard) { Text("Добавить демо-карту") }
                            }
                        }
                    }
                }
            }
            item { PrimaryButton("Повторить заказ", Modifier.fillMaxWidth(), onClick = onRepeat) }
        }
    }
}

@Composable
private fun OrderProgress(order: Order, onComplete: () -> Unit, onSimulateReady: () -> Unit) {
    val now by rememberClock(if (order.completed || order.demoReady) 60_000 else 1_000)
    val ready = order.isReady(now)
    val seconds = ((order.readyAt - now + 999) / 1000).coerceAtLeast(0)
    Panel {
        SectionTitle(order.status(now))
        LabelValue(order.table?.let { "Стол №$it" } ?: "Самовывоз", shopDateTime(order.readyAt))
        if (!order.completed && !ready) {
            Quiet("До готовности")
            val time = String.format(Locale.ROOT, "%02d:%02d", seconds / 60 % 60, seconds % 60)
            Heading(if (seconds >= 3600) (seconds / 3600).toString() + ":" + time else time)
            TextButton(onSimulateReady) { Text("Смоделировать готовность") }
        }
        if (!order.completed && ready) {
            if (order.table == null) {
                Quiet("Покажите код бариста при получении.")
                QrImage(order.qr, "QR-код выдачи заказа #" + order.number, Modifier.align(Alignment.CenterHorizontally))
            } else {
                Quiet("Заказ готов к подаче.")
            }
            PrimaryButton("Отметить получение в демо", Modifier.fillMaxWidth(), onClick = onComplete)
        }
    }
}

@Composable
internal fun QrImage(payload: String, description: String, modifier: Modifier = Modifier) {
    val qr by produceState<ImageBitmap?>(null, payload) {
        value = withContext(Dispatchers.Default) {
            val size = 240
            val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, size, size)
            val pixels = IntArray(size * size) { index ->
                if (matrix[index % size, index / size]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
            Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }
    Box(modifier.size(216.dp).clip(RoundedCornerShape(16.dp)).background(Color.White), contentAlignment = Alignment.Center) {
        qr?.let { Image(it, description, Modifier.size(192.dp)) }
    }
}
