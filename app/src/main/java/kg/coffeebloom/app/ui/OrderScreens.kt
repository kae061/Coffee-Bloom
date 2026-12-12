package kg.coffeebloom.app.ui

import kg.coffeebloom.app.*

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.ui.unit.sp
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
            items(slots, key = { it }, contentType = { "slot" }) { time -> OptionChip(shopTime(time), pickup == time) { onChange(time) } }
        }
    }
}

@Composable
internal fun CartScreen(
    customer: Customer, comment: String, onComment: (String) -> Unit, onClose: () -> Unit, onMenu: () -> Unit,
    onLocation: () -> Unit, onCode: () -> Unit, onClear: () -> Unit, onAdjust: (String, Int) -> Unit, onCheckout: () -> Unit
) {
    var removeKey by rememberSaveable { mutableStateOf<String?>(null) }
    val cart = customer.cart
    val total = cart.sumOf(CartLine::price)
    val count = cart.sumOf(CartLine::quantity)
    val itemCount = "$count шт."
    Column(Modifier.bloomSheet().imePadding()) {
        SheetHeader("Корзина", onClose) {
            if (cart.isNotEmpty()) {
                IconButton({ removeKey = "" }, colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Icon(Icons.Filled.Delete, "Очистить корзину")
                }
            }
        }
        if (cart.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionTitle("Корзина пуста")
                    Quiet("Выберите напиток или десерт из меню.")
                    PrimaryButton("Открыть меню", Modifier.fillMaxWidth(), onClick = onMenu)
                }
            }
        } else {
            PageList(Modifier.weight(1f)) {
                item("cart-venue", "venue") {
                    ActionRow(customer.table?.let { "К столику №$it" } ?: "С собой", "Coffee Bloom · Бишкек", onLocation)
                }
                item("cart-title", "heading") {
                    Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Заказ", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        Quiet(itemCount)
                    }
                }
                items(cart, key = CartLine::key, contentType = { "cart-product" }) { line ->
                    Panel {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Photo(line.productId, Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)))
                            Column(Modifier.weight(1f)) {
                                Text(line.product.name, color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp)
                                Quiet(line.summary)
                                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(som(line.price), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                                    Box(Modifier.background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)) {
                                        Quantity(line.quantity, {
                                            if (it == 0) removeKey = line.key else onAdjust(line.key, it - line.quantity)
                                        }, removable = true)
                                    }
                                }
                            }
                        }
                    }
                }
                item("cart-comment", "field") {
                    TextField(comment, { onComment(it.take(200)) }, Modifier.fillMaxWidth().heightIn(min = 104.dp),
                        placeholder = { Text("Комментарий к заказу") }, shape = RoundedCornerShape(20.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface, unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
                        ))
                }
                item("cart-total", "receipt") {
                    FilledTonalButton(onCode, Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 14.dp).height(56.dp)) {
                        Text("Ввести промокод")
                    }
                    LabelValue(itemCount, som(total))
                    Spacer(Modifier.height(12.dp))
                    LabelValue("Итого", som(total), emphasize = true)
                }
            }
            PrimaryButton("Оформить заказ — ${som(total)}", Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).height(56.dp),
                onClick = onCheckout)
        }
    }
    removeKey?.let { key ->
        val line = cart.firstOrNull { it.key == key }
        AlertDialog(
            onDismissRequest = { removeKey = null },
            title = { Text(if (key.isEmpty()) "Очистить корзину?" else "Удалить товар?") },
            text = { Text(line?.product?.name ?: "Все позиции будут удалены из корзины.") },
            confirmButton = {
                TextButton({
                    if (key.isEmpty()) onClear()
                    else if (line != null) onAdjust(line.key, -line.quantity)
                    removeKey = null
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton({ removeKey = null }) { Text("Отмена") } }
        )
    }
}

@Composable
internal fun CheckoutScreen(
    customer: Customer, onBack: () -> Unit, onLink: () -> Unit, onLocation: () -> Unit,
    onPlace: (Long?, Payment, Boolean, Boolean) -> Unit
) {
    var pickup by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedPayment by rememberSaveable { mutableStateOf(Payment.AtCafe) }
    var cup by rememberSaveable { mutableStateOf(false) }
    var points by rememberSaveable { mutableStateOf(false) }
    val payment = if (customer.demoCard) selectedPayment else Payment.AtCafe
    val quote = customer.quote(cup, points)
    val eligible = customer.cups > 0 && customer.cart.any { it.product.category == Category.Coffee }
    Column(Modifier.bloomSheet()) {
        SheetHeader("Оформление", onBack)
        PageList(Modifier.weight(1f)) {
            item("checkout-location", "venue") {
                ActionRow(customer.table?.let { "К столику №$it" } ?: "С собой", "Coffee Bloom · Бишкек", onLocation)
            }
            item("checkout-time", "panel") {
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
            item("checkout-payment", "panel") {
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
                item("checkout-bonuses", "panel") {
                    Panel {
                        SectionTitle("Бонусы и абонемент")
                        if (eligible) ToggleRow("Использовать чашку · доступно " + customer.cups, cup) { cup = it }
                        if (customer.points > 0) ToggleRow("Списать баллы · доступно " + customer.points, points) { points = it }
                    }
                }
            }
            item("checkout-receipt", "panel") {
                Panel {
                    LabelValue("Товары", som(quote.subtotal))
                    if (quote.cupDiscount > 0) LabelValue("По абонементу", "−" + som(quote.cupDiscount))
                    if (quote.points > 0) LabelValue("Списано баллов", "−" + som(quote.points))
                    LabelValue("Итого", som(quote.total), emphasize = true)
                    if (quote.earned > 0) Quiet("После получения начислим " + quote.earned + " баллов.")
                }
            }
        }
        PrimaryButton(
            if (payment == Payment.DemoCard && quote.total > 0) "Демо-оплата · " + som(quote.total) else "Подтвердить заказ · " + som(quote.total),
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).height(56.dp),
            customer.cart.isNotEmpty() && (pickup != null || customer.table != null)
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
internal fun OrdersScreen(orders: List<Order>, onOrder: (Order) -> Unit, onMenu: () -> Unit, onBack: () -> Unit) {
    val now by rememberClock(30_000)
    Column(Modifier.bloomSheet()) {
        SheetHeader("Мои заказы", onBack)
        PageList {
            if (orders.isEmpty()) {
                item("empty-orders", "panel") {
                    Panel {
                        Quiet("Здесь появятся предзаказы, статусы и история.")
                        PrimaryButton("Выбрать из меню", Modifier.fillMaxWidth(), onClick = onMenu)
                    }
                }
            }
            items(orders, key = Order::id, contentType = { "order-card" }) { order ->
                Panel(Modifier.clickable { onOrder(order) }) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("#" + order.number, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        StatusBadge(order.status(now))
                    }
                    LabelValue(shopDateTime(order.readyAt), som(order.total))
                }
            }
        }
    }
}

@Composable
internal fun OrderScreen(
    order: Order, onBack: () -> Unit, onComplete: () -> Unit, onRepeat: () -> Unit,
    hasCard: Boolean, onLinkCard: () -> Unit, onTip: (Int) -> Unit, onSimulateReady: () -> Unit,
    onEdit: () -> Unit = {}
) {
    val palette = MaterialTheme.colorScheme
    var tip by rememberSaveable { mutableIntStateOf(0) }
    val now by rememberClock(if (order.completed || order.demoReady) 60_000 else 1_000)
    val ready = order.isReady(now)
    Column(Modifier.bloomSheet()) {
        SheetHeader("Заказ #" + order.number, onBack)
        PageList(Modifier.weight(1f)) {
            item("order-status", "status") { OrderProgress(order, now, onSimulateReady) }
            if (order.canEdit(now)) item("edit-order") {
                ActionRow("Изменить заказ", "Количество, размер, добавки и комментарий", onEdit)
            }
            if (!order.completed && ready && order.table == null) {
                item("pickup-qr", "qr") {
                    Panel {
                        SectionTitle("Покажи QR бариста")
                        QrImage(order.qr, "QR-код выдачи заказа #" + order.number, Modifier.align(Alignment.CenterHorizontally))
                    }
                }
            }
            item("order-details", "panel") {
                Panel {
                    SectionTitle("Состав заказа")
                    order.lines.forEach { line ->
                        LabelValue(line.product.name + " ×" + line.quantity, som(line.price))
                        Quiet(line.summary)
                    }
                    if (order.comment.isNotEmpty()) Quiet("Комментарий: " + order.comment)
                    HorizontalDivider(color = palette.outlineVariant)
                    LabelValue(if (order.payment == Payment.DemoCard && order.total > 0) "Демо-оплата" else "Итого",
                        som(order.total), emphasize = true)
                    if (order.completed && order.earnedPoints > 0) Quiet("Начислено баллов · " + order.earnedPoints)
                }
            }
            if (order.completed) {
                item("order-tip", "panel") {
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
        }
        if (order.completed || ready) {
            PrimaryButton(if (order.completed) "Повторить заказ" else "Отметить получение в демо",
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).height(56.dp),
                onClick = if (order.completed) onRepeat else onComplete)
        }
    }
}

@Composable
private fun OrderProgress(order: Order, now: Long, onSimulateReady: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    val ready = order.isReady(now)
    val seconds = ((order.readyAt - now + 999) / 1000).coerceAtLeast(0)
    Panel {
        StatusBadge(order.status(now))
        Heading(if (order.completed) "Заказ получен" else if (ready) "Заказ готов" else "Готовим к ${shopTime(order.readyAt)}")
        val stage = when {
            order.completed || ready -> 2
            order.status(now) == "Готовится" -> 1
            else -> 0
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Принят", "Готовится", "Готов").forEachIndexed { index, label ->
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.fillMaxWidth().height(4.dp).background(if (index <= stage) palette.primary else palette.outlineVariant, CircleShape))
                    Quiet(label)
                }
            }
        }
        LabelValue(order.table?.let { "Стол №$it" } ?: "Самовывоз", shopDateTime(order.readyAt))
        if (!order.completed && !ready) {
            Quiet("До готовности")
            val time = String.format(Locale.ROOT, "%02d:%02d", seconds / 60 % 60, seconds % 60)
            Heading(if (seconds >= 3600) (seconds / 3600).toString() + ":" + time else time)
            TextButton(onSimulateReady) { Text("Смоделировать готовность") }
        }
        if (!order.completed && ready && order.table != null) Quiet("Заказ готов к подаче.")
    }
}

@Composable
private fun StatusBadge(label: String) {
    val palette = MaterialTheme.colorScheme
    Text(label, Modifier.background(palette.surfaceVariant, CircleShape).padding(horizontal = 12.dp, vertical = 4.dp),
        color = palette.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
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
