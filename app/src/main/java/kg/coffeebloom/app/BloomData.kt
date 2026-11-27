package kg.coffeebloom.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

internal const val DEMO_SMS = "123456"
internal const val CUP_PACK_PRICE = 850
internal const val GIFT_PRICE = 260
internal const val TABLE_PREFIX = "BLOOM-TABLE:"
internal const val ORDER_PREFIX = "BLOOM-PICKUP:"
internal const val GIFT_PREFIX = "BLOOM-GIFT:"
internal val shopZone: ZoneId = ZoneId.of("Asia/Bishkek")
private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
private val dateTimeFormat = DateTimeFormatter.ofPattern("d MMMM, HH:mm", Locale.forLanguageTag("ru-KG"))

internal fun shopTime(millis: Long): String = Instant.ofEpochMilli(millis).atZone(shopZone).format(timeFormat)
internal fun shopDateTime(millis: Long): String = Instant.ofEpochMilli(millis).atZone(shopZone).format(dateTimeFormat)
internal fun som(amount: Int): String = "$amount сом"

internal fun serviceSlots(day: LocalDate, now: Long, stepMinutes: Int, leadMinutes: Int, beforeClose: Int): List<Long> {
    val opens = day.atTime(8, 0).atZone(shopZone).toInstant().toEpochMilli()
    val closes = day.atTime(20, 0).atZone(shopZone).toInstant().toEpochMilli()
    val step = stepMinutes * 60_000L
    val first = opens + (maxOf(0L, now + leadMinutes * 60_000L - opens) + step - 1) / step * step
    return (first..(closes - beforeClose * 60_000L) step step).toList()
}

internal enum class Category(val title: String) {
    All("Всё"), Coffee("Кофе"), Cold("Холодное"), Dessert("Десерты")
}

internal data class Product(
    val id: String, val name: String, val description: String,
    val category: Category, val price: Int, val volume: Int = 0
) {
    val isDrink get() = volume > 0
    val hasMilk get() = isDrink && id != "tonic"
}

internal val products = listOf(
    Product("cappuccino", "Капучино", "Двойной эспрессо с воздушной молочной пеной", Category.Coffee, 220, 250),
    Product("cortado", "Кортадо", "Эспрессо и тёплое молоко в равных пропорциях", Category.Coffee, 190, 120),
    Product("tonic", "Эспрессо-тоник", "Тоник, апельсин, лёд и двойной эспрессо", Category.Cold, 260, 300),
    Product("flat_white", "Флэт уайт", "Двойной эспрессо и молочная микропена", Category.Coffee, 240, 200),
    Product("matcha", "Матча со льдом", "Японская матча с холодным молоком", Category.Cold, 280, 300),
    Product("croissant", "Круассан", "Слоёное тесто на сливочном масле", Category.Dessert, 170),
    Product("brownie", "Брауни", "Тёмный шоколад и морская соль", Category.Dessert, 210),
    Product("lemon_cake", "Лимонный кекс", "Лимонная цедра и тонкая глазурь", Category.Dessert, 185)
)

internal val productById = products.associateBy(Product::id)

@Serializable
internal enum class Milk(val title: String, val extra: Int) {
    Regular("Коровье", 0), Oat("Овсяное", 45), Coconut("Кокосовое", 45)
}

@Serializable
internal enum class Syrup(val title: String, val extra: Int) {
    None("Без сиропа", 0), Vanilla("Ваниль", 30), Caramel("Карамель", 30)
}

@Serializable
internal data class DrinkOptions(
    val large: Boolean = false, val milk: Milk = Milk.Regular,
    val syrup: Syrup = Syrup.None, val sugar: Int = 0
)

@Serializable
internal data class CartLine(val productId: String, val options: DrinkOptions = DrinkOptions(), val quantity: Int = 1) {
    val key get() = "$productId/" + options.large + "/" + options.milk.name + "/" + options.syrup.name + "/" + options.sugar
    val product get() = productById.getValue(productId)
    val volume get() = product.volume + if (options.large) 100 else 0
    val unitPrice get() = product.price + (if (options.large) 40 else 0) + options.milk.extra + options.syrup.extra
    val price get() = unitPrice * quantity
    val summary get() = if (product.isDrink) buildList {
        add("$volume мл")
        if (product.hasMilk) add(options.milk.title)
        if (options.syrup != Syrup.None) add(options.syrup.title)
        add(if (options.sugar == 0) "Без сахара" else "Сахар ×" + options.sugar)
    }.joinToString(" · ") else product.description
}

internal fun List<CartLine>.withLine(line: CartLine): List<CartLine> {
    val existing = indexOfFirst { it.productId == line.productId && it.options == line.options }
    if (existing < 0) return this + line
    return mapIndexed { index, item ->
        if (index == existing) item.copy(quantity = (item.quantity + line.quantity).coerceAtMost(99)) else item
    }
}

@Serializable
internal data class Order(
    val id: String, val lines: List<CartLine>, val total: Int, val readyAt: Long,
    val table: Int? = null, val completed: Boolean = false, val tip: Int = 0, val earnedPoints: Int = 0,
    val payment: Payment = Payment.AtCafe, val demoReady: Boolean = false
) {
    val number get() = id.take(6).uppercase(Locale.ROOT)
    val qr get() = ORDER_PREFIX + id
    fun isReady(now: Long): Boolean = demoReady || now >= readyAt
}

@Serializable
internal enum class Payment(val title: String) {
    AtCafe("При получении"), DemoCard("Демо-карта •• 4242")
}

@Serializable
internal data class Customer(
    val name: String = "", val cart: List<CartLine> = emptyList(), val table: Int? = null,
    val demoCard: Boolean = false, val orders: List<Order> = emptyList(), val points: Int = 0, val cups: Int = 0
)

@Serializable
internal data class Booking(val owner: String, val table: Int, val startsAt: Long) {
    val endsAt get() = startsAt + 60 * 60_000L
}

@Serializable
internal data class Gift(val id: String, val sender: String, val recipient: String, val used: Boolean = false) {
    val code get() = GIFT_PREFIX + id
}

@Serializable
internal data class BloomData(
    val phone: String? = null, val customers: Map<String, Customer> = emptyMap(),
    val bookings: List<Booking> = emptyList(), val gifts: List<Gift> = emptyList()
) {
    val customer get() = phone?.let(customers::get)
}

internal data class Table(val number: Int, val seats: Int, val area: String)

internal val tables = listOf(
    Table(1, 2, "У окна"), Table(2, 2, "У окна"), Table(3, 4, "Центр"),
    Table(4, 4, "Центр"), Table(5, 2, "У стойки"), Table(6, 6, "Большой стол")
)

internal fun BloomData.isTableFree(table: Int, start: Long): Boolean =
    bookings.none { it.table == table && it.startsAt < start + 60 * 60_000L && start < it.endsAt }

internal data class Quote(val subtotal: Int, val cupDiscount: Int, val points: Int) {
    val total get() = subtotal - cupDiscount - points
    val earned get() = total / 20
}

internal fun Customer.quote(useCup: Boolean, usePoints: Boolean): Quote {
    val subtotal = cart.sumOf(CartLine::price)
    val cup = if (useCup && cups > 0) {
        cart.filter { it.product.category == Category.Coffee }.maxOfOrNull { it.product.price } ?: 0
    } else 0
    val spent = if (usePoints) minOf(points, (subtotal - cup) / 2) else 0
    return Quote(subtotal, cup, spent)
}

internal fun normalizePhone(input: String): String? {
    val compact = input.trim().filterNot { it.isWhitespace() || it in "()-" }
    val digits = compact.removePrefix("+")
    if (digits.any { it !in '0'..'9' }) return null
    return when {
        compact.startsWith("+") && digits.length in 8..15 && digits.first() != '0' -> "+$digits"
        digits.length == 12 && digits.startsWith("996") -> "+$digits"
        digits.length == 10 && digits.startsWith("0") -> "+996" + digits.drop(1)
        digits.length == 9 && !digits.startsWith("0") -> "+996$digits"
        else -> null
    }
}

internal class BloomStore(context: Context) {
    private val preferences = context.getSharedPreferences("coffee_bloom", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val writes = Channel<BloomData>(Channel.CONFLATED)

    var data by mutableStateOf(BloomData())
        private set
    var loaded by mutableStateOf(false)
        private set

    init {
        scope.launch {
            data = withContext(Dispatchers.IO) {
                preferences.getString("state", null)?.let { saved ->
                    runCatching { json.decodeFromString<BloomData>(saved) }.getOrNull()
                } ?: BloomData()
            }
            loaded = true
        }
        scope.launch(Dispatchers.IO) {
            for (snapshot in writes) {
                preferences.edit().putString("state", json.encodeToString(snapshot)).apply()
            }
        }
    }

    private fun update(next: BloomData) {
        data = next
        writes.trySend(next)
    }

    fun editCustomer(change: (Customer) -> Customer) {
        val phone = data.phone ?: return
        val customer = data.customer ?: return
        update(data.copy(customers = data.customers + (phone to change(customer))))
    }

    fun signIn(phone: String) {
        update(data.copy(phone = phone, customers = data.customers + (phone to (data.customers[phone] ?: Customer()))))
    }

    fun signOut() = update(data.copy(phone = null))

    fun adjustCartQuantity(lineKey: String, delta: Int) {
        editCustomer { customer ->
            val updated = customer.cart.mapNotNull { line ->
                if (line.key != lineKey) line else {
                    val quantity = (line.quantity + delta).coerceIn(0, 99)
                    if (quantity > 0) line.copy(quantity = quantity) else null
                }
            }
            customer.copy(cart = updated)
        }
    }

    fun placeOrder(pickup: Long?, payment: Payment, useCup: Boolean, usePoints: Boolean): Order? {
        val customer = data.customer ?: return null
        if (customer.cart.isEmpty() || (payment == Payment.DemoCard && !customer.demoCard)) return null
        val now = System.currentTimeMillis()
        val readyAt = if (customer.table != null) now + 5 * 60_000L else {
            if (pickup == null || pickup < now + 4 * 60_000L) return null
            pickup
        }
        val quote = customer.quote(useCup, usePoints)
        val order = Order(UUID.randomUUID().toString(), customer.cart, quote.total, readyAt,
            customer.table, earnedPoints = quote.earned, payment = payment)
        editCustomer {
            it.copy(cart = emptyList(), orders = listOf(order) + it.orders,
                points = it.points - quote.points, cups = it.cups - if (quote.cupDiscount > 0) 1 else 0)
        }
        return order
    }

    fun completeOrder(id: String) {
        val order = data.customer?.orders?.firstOrNull { it.id == id } ?: return
        if (order.completed || !order.isReady(System.currentTimeMillis())) return
        editCustomer { customer ->
            customer.copy(points = customer.points + order.earnedPoints,
                orders = customer.orders.map { if (it.id == id) it.copy(completed = true) else it })
        }
    }

    fun simulateReady(id: String) {
        editCustomer { customer ->
            customer.copy(orders = customer.orders.map { order ->
                if (order.id == id && !order.completed) order.copy(demoReady = true) else order
            })
        }
    }

    fun addTip(id: String, amount: Int): Boolean {
        val customer = data.customer ?: return false
        val order = customer.orders.firstOrNull { it.id == id } ?: return false
        if (!customer.demoCard || !order.completed || order.tip > 0 || amount !in listOf(50, 100, 150)) return false
        editCustomer { it.copy(orders = it.orders.map { item -> if (item.id == id) item.copy(tip = amount) else item }) }
        return true
    }

    fun book(table: Int, whenAt: Long): Boolean {
        val owner = data.phone ?: return false
        if (whenAt <= System.currentTimeMillis() || !data.isTableFree(table, whenAt)) return false
        update(data.copy(bookings = data.bookings + Booking(owner, table, whenAt)))
        return true
    }

    fun cancelBooking(booking: Booking) {
        if (booking.owner == data.phone) update(data.copy(bookings = data.bookings - booking))
    }

    fun buyPass(): Boolean {
        if (data.customer?.demoCard != true) return false
        editCustomer { it.copy(cups = it.cups + 5) }
        return true
    }

    fun buyGift(recipient: String): Gift? {
        val sender = data.phone ?: return null
        if (data.customer?.demoCard != true || sender == recipient) return null
        val gift = Gift(UUID.randomUUID().toString(), sender, recipient)
        update(data.copy(gifts = listOf(gift) + data.gifts))
        return gift
    }

    fun redeemGift(code: String): Boolean {
        val phone = data.phone ?: return false
        val gift = data.gifts.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) && it.recipient == phone && !it.used }
            ?: return false
        val customer = data.customers.getValue(phone)
        update(data.copy(
            customers = data.customers + (phone to customer.copy(cups = customer.cups + 1)),
            gifts = data.gifts.map { if (it.id == gift.id) it.copy(used = true) else it }
        ))
        return true
    }
}
