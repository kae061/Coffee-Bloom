package kg.coffeebloom.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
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
internal const val DEMO_PHONE = "+996555123456"
internal const val WELCOME_CUP_STEPS = 5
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
    val id: String, val name: String, val description: String, val details: String,
    val category: Category, val price: Int, val volume: Int = 0,
    val hasMilk: Boolean = false, val largeVolume: Int = volume + 100,
    val calories: Int? = null, val available: Boolean = true
) {
    val isDrink get() = volume > 0
}

internal val seedProducts = listOf(
    Product("cappuccino", "Капучино", "Эспрессо и молочная пена",
        "Двойной эспрессо с тёплым молоком и воздушной пеной. Молоко смягчает кофейную горчинку.",
        Category.Coffee, 220, 250, hasMilk = true),
    Product("cortado", "Кортадо", "Эспрессо и тёплое молоко",
        "Эспрессо и тёплое молоко в равных пропорциях. Небольшая порция с выраженным кофейным вкусом.",
        Category.Coffee, 190, 120, hasMilk = true),
    Product("tonic", "Эспрессо-тоник", "Тоник, апельсин и лёд",
        "Двойной эспрессо поверх тоника со льдом. Апельсин добавляет цитрусовую свежесть к лёгкой горчинке.",
        Category.Cold, 260, 300),
    Product("flat_white", "Флэт уайт", "Двойной эспрессо и молоко",
        "Двойной эспрессо с тёплым молоком и тонким слоем микропены. Вкус кофе выражен сильнее, чем в нашем капучино.",
        Category.Coffee, 240, 200, hasMilk = true),
    Product("matcha", "Матча со льдом", "Японская матча и молоко",
        "Японская матча с холодным молоком и льдом. У чая мягкий травянистый вкус, молоко добавляет сливочности.",
        Category.Cold, 280, 300, hasMilk = true),
    Product("croissant", "Круассан", "Слоёное тесто на масле",
        "Классический круассан на сливочном масле. Хрустящая золотистая корочка и воздушные слои внутри.",
        Category.Dessert, 170),
    Product("brownie", "Брауни", "Тёмный шоколад и соль",
        "Плотный брауни из тёмного шоколада с влажной серединкой. Щепотка морской соли подчёркивает вкус какао.",
        Category.Dessert, 210),
    Product("lemon_cake", "Лимонный кекс", "Цедра и тонкая глазурь",
        "Мягкий кекс с лимонной цедрой и тонким слоем глазури. Сладкий вкус с лёгкой цитрусовой кислинкой.",
        Category.Dessert, 185),
    Product("espresso", "Эспрессо", "Концентрированный кофе",
        "Небольшая порция чёрного кофе с плотной крема и долгим послевкусием. Доступна двойная порция.",
        Category.Coffee, 115, 30, largeVolume = 60),
    Product("americano", "Американо", "Эспрессо и горячая вода",
        "Эспрессо, разбавленный горячей водой. У американо мягче плотность, при этом кофейный вкус остаётся выраженным.",
        Category.Coffee, 165, 200),
    Product("latte", "Латте", "Эспрессо и тёплое молоко",
        "Большая порция тёплого молока с эспрессо и тонким слоем пены. Мягкий сливочный вкус.",
        Category.Coffee, 255, 300, hasMilk = true),
    Product("filter_coffee", "Фильтр-кофе", "Чёрный кофе из фильтра",
        "Горячая вода проходит через молотые зёрна и бумажный фильтр. Напиток получается лёгким, с чистым послевкусием.",
        Category.Coffee, 205, 250),
    Product("cold_brew", "Колд брю", "Кофе холодной заварки",
        "Молотый кофе настаивается в холодной воде и подаётся со льдом. Мягкий вкус с лёгкой горчинкой.",
        Category.Cold, 250, 300),
    Product("iced_latte", "Айс-латте", "Эспрессо, молоко и лёд",
        "Холодное молоко со льдом и порцией эспрессо. Перед первым глотком перемешайте слои.",
        Category.Cold, 275, 300, hasMilk = true),
    Product("carrot_cake", "Морковный торт", "Пряный бисквит и крем",
        "Морковный бисквит с мягкими специями, кремом из сливочного сыра и грецкими орехами.",
        Category.Dessert, 275),
    Product("cinnamon_bun", "Булочка с корицей", "Корица и сахарная глазурь",
        "Мягкая булочка с корицей между слоями теста и тонкой сахарной глазурью.",
        Category.Dessert, 190),
    Product("cheesecake", "Чизкейк", "Сливочный сыр и песочная основа",
        "Запечённый чизкейк со сливочной начинкой на тонком песочном корже.",
        Category.Dessert, 290)
)

internal object CatalogState {
    var items by mutableStateOf(seedProducts)
}
internal val products get() = CatalogState.items
internal val productById get() = products.associateBy(Product::id)

@Serializable
internal enum class Milk(val title: String, val extra: Int) {
    Regular("Коровье", 0), Oat("Овсяное", 45), Coconut("Кокосовое", 45)
}

@Serializable
internal enum class Syrup(val title: String, val extra: Int) {
    None("Без сиропа", 0), Vanilla("Ваниль", 30), Caramel("Карамель", 30)
}

@Serializable
internal enum class CoffeeBeans(val title: String) {
    House("Бленд Bloom"), Brazil("Бразилия"), Ethiopia("Эфиопия")
}

@Serializable
internal enum class FoamLevel(val title: String) {
    Regular("Классическая"), Light("Лёгкая"), Extra("Пышная")
}

internal enum class UiDesignMode { Classic, EditorialAlt }

@Serializable
internal data class DrinkOptions(
    val large: Boolean = false, val milk: Milk = Milk.Regular,
    val syrup: Syrup = Syrup.None, val sugar: Int = 0,
    val beans: CoffeeBeans = CoffeeBeans.House, val foam: FoamLevel = FoamLevel.Regular,
    val medium: Boolean = false
) {
    val size get() = when { large -> CupSize.Large; medium -> CupSize.Medium; else -> CupSize.Small }
    fun volume(product: Product) = when(size) {
        CupSize.Small -> product.volume
        CupSize.Medium -> (product.volume + product.largeVolume) / 2
        CupSize.Large -> product.largeVolume
    }
}

@Serializable
internal enum class CupSize(val title: String, val extra: Int) {
    Small("S", 0), Medium("M", 20), Large("L", 40)
}

@Serializable
internal data class CartLine(val productId: String, val options: DrinkOptions = DrinkOptions(), val quantity: Int = 1,
    val basePrice: Int? = null) {
    val key get() = "$productId/" + options.large + "/" + options.milk.name + "/" + options.syrup.name + "/" + options.sugar +
        (if (options.beans != CoffeeBeans.House || options.foam != FoamLevel.Regular) "/${options.beans.name}/${options.foam.name}" else "") +
        (if (options.medium && !options.large) "/M" else "")
    val product get() = productById.getValue(productId)
    val volume get() = options.volume(product)
    val unitPrice get() = (basePrice ?: product.price) + options.size.extra + options.milk.extra + options.syrup.extra
    val price get() = unitPrice * quantity
    val summary get() = if (product.isDrink) buildList {
        add("$volume мл")
        if (product.hasMilk) add(options.milk.title)
        if (options.syrup != Syrup.None) add(options.syrup.title)
        add(if (options.sugar == 0) "Без сахара" else "Сахар ×" + options.sugar)
        if (options.beans != CoffeeBeans.House) add(options.beans.title)
        if (product.hasMilk && options.foam != FoamLevel.Regular) add("Пенка: ${options.foam.title.lowercase()}")
    }.joinToString(" · ") else product.description
}

internal fun List<CartLine>.withLine(selection: CartLine): List<CartLine> {
    val line = selection.copy(basePrice = null)
    val existing = indexOfFirst { it.productId == line.productId && it.options == line.options }
    if (existing < 0) return this + line
    return mapIndexed { index, item ->
        if (index == existing) item.copy(quantity = (item.quantity + line.quantity).coerceAtMost(99)) else item
    }
}

internal fun List<CartLine>.withQuantityChange(lineKey: String, delta: Int): List<CartLine> = mapNotNull { line ->
    if (line.key != lineKey) line else {
        val quantity = (line.quantity + delta).coerceIn(0, 99)
        if (quantity == 0) null else line.copy(quantity = quantity)
    }
}

@Serializable
internal data class Order(
    val id: String, val lines: List<CartLine>, val total: Int, val readyAt: Long,
    val table: Int? = null, val completed: Boolean = false, val tip: Int = 0, val earnedPoints: Int = 0,
    val payment: Payment = Payment.AtCafe, val demoReady: Boolean = false, val comment: String = "",
    val usedBenefits: Boolean = false
) {
    val number get() = id.take(6).uppercase(Locale.ROOT)
    val qr get() = ORDER_PREFIX + id
    fun isReady(now: Long): Boolean = demoReady || now >= readyAt
    fun canEdit(now: Long): Boolean = !completed && !isReady(now) && !usedBenefits && earnedPoints == total / 20 && total == lines.sumOf(CartLine::price)
}

@Serializable
internal enum class Payment(val title: String) {
    AtCafe("При получении"), DemoCard("Демо-карта •• 4242")
}

@Serializable
internal data class Customer(
    val name: String = "", val cart: List<CartLine> = emptyList(), val table: Int? = null,
    val demoCard: Boolean = false, val orders: List<Order> = emptyList(), val points: Int = 0, val cups: Int = 0,
    val welcomeCupSteps: Int = 1, val usualDrink: CartLine? = null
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
    val bookings: List<Booking> = emptyList(), val gifts: List<Gift> = emptyList(),
    val onboardingSeen: Boolean = false, val guestUsualDrink: CartLine? = null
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
    val prefix = when {
        compact.startsWith("+") -> "+"
        compact.startsWith("00") -> "00"
        else -> ""
    }
    val digits = compact.removePrefix(prefix)
    if (digits.any { it !in '0'..'9' }) return null
    return when {
        prefix.isNotEmpty() -> digits.takeIf { it.length in 8..15 && it.first() != '0' }?.let { "+$it" }
        digits.length == 9 && digits.first() != '0' -> "+996$digits"
        digits.length == 10 && digits.first() == '0' -> "+996" + digits.drop(1)
        digits.length in 10..15 && digits.first() != '0' -> "+$digits"
        else -> null
    }
}

internal class BloomStore(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = context.getSharedPreferences("coffee_bloom", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val writes = Channel<BloomData>(Channel.CONFLATED)
    val repository = (context.applicationContext as BloomApplication).repository
    val settings = BloomPreferences(context)
    private val catalogClient = PilotOrderClient(context)
    val apiOrigin get() = catalogClient.savedOrigin

    fun saveApiOrigin(input: String): Boolean {
        val valid = catalogClient.parseOrigin(input) ?: return false
        catalogClient.selectOrigin(valid)
        return true
    }

    var data by mutableStateOf(BloomData())
        private set
    var loaded by mutableStateOf(false)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var saveError by mutableStateOf<String?>(null)
        private set
    var syncing by mutableStateOf(false)
        private set
    var syncMessage by mutableStateOf<String?>(null)
        private set
    var lastSync by mutableStateOf(repository.lastSync)
        private set

    var designMode by mutableStateOf(runCatching {
        UiDesignMode.valueOf(preferences.getString("ui_design_bloom_v2", null) ?: "EditorialAlt")
    }.getOrDefault(UiDesignMode.EditorialAlt))
        private set
    var favorites by mutableStateOf(preferences.getStringSet("favorites", emptySet())?.toSet().orEmpty())
        private set
    var searchHistory by mutableStateOf(runCatching {
        json.decodeFromString<List<String>>(preferences.getString("search_history", null) ?: "[]")
    }.getOrDefault(emptyList()))
        private set

    fun toggleDesign() {
        designMode = if (designMode == UiDesignMode.Classic) UiDesignMode.EditorialAlt else UiDesignMode.Classic
        preferences.edit().putString("ui_design_bloom_v2", designMode.name).apply()
        UsualDrinkWidget.refresh(appContext, this)
    }

    fun toggleFavorite(id: String) {
        favorites = if (id in favorites) favorites - id else favorites + id
        val value = id in favorites
        scope.launch { runCatching { repository.setFavorite(id, value) }.onFailure {
            saveError = "Не удалось сохранить избранное. Повторите попытку."
        } }
    }

    val usualDrink: CartLine?
        get() = (if (data.phone == null) data.guestUsualDrink else data.customer?.usualDrink)
            ?.takeIf { productById[it.productId]?.isDrink == true }

    fun toggleUsualDrink(line: CartLine) {
        if (productById[line.productId]?.isDrink != true) return
        val selected = if (usualDrink?.key == line.key) null else line.copy(quantity = 1)
        if (data.phone == null) update(data.copy(guestUsualDrink = selected))
        else editCustomer { it.copy(usualDrink = selected) }
    }

    fun rememberSearch(query: String) {
        val term = query.trim().take(80)
        if (term.isBlank()) return
        searchHistory = (listOf(term) + searchHistory.filterNot { it.equals(term, true) }).take(8)
        preferences.edit().putString("search_history", json.encodeToString(searchHistory)).apply()
    }

    fun clearSearchHistory() {
        searchHistory = emptyList()
        preferences.edit().remove("search_history").apply()
    }

    init {
        reload()
        scope.launch {
            repository.menu.catch { loadError = "Не удалось прочитать меню из базы. Повторите открытие." }.collectLatest { rows ->
                if (rows.isNotEmpty()) {
                    CatalogState.items = rows.map(DrinkRecord::product)
                    favorites = rows.filter(DrinkRecord::favorite).map { it.id }.toSet()
                }
            }
        }
        scope.launch {
            for (snapshot in writes) {
                runCatching { repository.save(snapshot) }
                    .onSuccess { saveError = null }
                    .onFailure { saveError = "Не удалось записать изменения на устройство. Повторите сохранение в настройках." }
            }
        }
    }

    fun reload() {
        scope.launch {
            loadError = null
            runCatching { repository.initialize() to repository.menu.first() }.onSuccess { (state, rows) ->
                CatalogState.items = rows.map(DrinkRecord::product)
                favorites = rows.filter(DrinkRecord::favorite).map { it.id }.toSet()
                data = state
                loaded = true
                UsualDrinkWidget.refresh(appContext, this@BloomStore)
            }.onFailure { loadError = "Не удалось открыть локальные данные. Сохранение не удалено." }
        }
    }

    fun retrySave() { writes.trySend(data) }

    fun syncMenu() {
        if (syncing) return
        scope.launch {
            syncing = true
            syncMessage = null
            try {
                val count = repository.syncCatalog()
                lastSync = repository.lastSync
                syncMessage = "Меню обновлено · $count позиций"
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (error: Exception) {
                syncMessage = if (error is IllegalStateException || error is IllegalArgumentException) error.message
                    else "Нет связи с сервером. Сохранённое меню доступно офлайн."
            } finally { syncing = false }
        }
    }

    private fun update(next: BloomData) {
        val previousPhone = data.phone
        val previousUsual = usualDrink
        data = next
        writes.trySend(next)
        if (previousPhone != next.phone || previousUsual != usualDrink) {
            UsualDrinkWidget.refresh(appContext, this)
        }
    }

    fun editCustomer(change: (Customer) -> Customer) {
        val phone = data.phone ?: return
        val customer = data.customer ?: return
        update(data.copy(customers = data.customers + (phone to change(customer))))
    }

    fun signIn(phone: String, guestCart: List<CartLine>, table: Int?) {
        val account = data.customers[phone] ?: Customer()
        val customer = account.copy(cart = guestCart.fold(account.cart) { cart, line -> cart.withLine(line) },
            table = table)
        update(data.copy(phone = phone, customers = data.customers + (phone to customer)))
    }

    fun signOut() = update(data.copy(phone = null))

    fun finishOnboarding() {
        if (!data.onboardingSeen) update(data.copy(onboardingSeen = true))
    }

    fun adjustCartQuantity(lineKey: String, delta: Int) {
        editCustomer { it.copy(cart = it.cart.withQuantityChange(lineKey, delta)) }
    }

    fun placeOrder(pickup: Long?, payment: Payment, useCup: Boolean, usePoints: Boolean, comment: String): Order? {
        val customer = data.customer ?: return null
        if (customer.cart.isEmpty() || customer.cart.any { !it.product.available } ||
            (payment == Payment.DemoCard && !customer.demoCard)) return null
        val now = System.currentTimeMillis()
        val readyAt = if (customer.table != null) now + 5 * 60_000L else {
            if (pickup == null || pickup < now + 4 * 60_000L) return null
            pickup
        }
        val quote = customer.quote(useCup, usePoints)
        val order = Order(UUID.randomUUID().toString(), customer.cart.map { it.copy(basePrice = it.product.price) }, quote.total, readyAt,
            customer.table, earnedPoints = quote.earned, payment = payment, comment = comment.trim(),
            usedBenefits = quote.cupDiscount > 0 || quote.points > 0)
        editCustomer {
            it.copy(cart = emptyList(), orders = listOf(order) + it.orders,
                points = it.points - quote.points, cups = it.cups - if (quote.cupDiscount > 0) 1 else 0)
        }
        if (settings.orderReminders) BloomBackground.scheduleOrder(appContext, order)
        return order
    }

    fun updateOrder(id: String, lines: List<CartLine>, comment: String): Boolean {
        val order = data.customer?.orders?.firstOrNull { it.id == id } ?: return false
        if (!order.canEdit(System.currentTimeMillis()) || lines.isEmpty() || comment.length > 300 ||
            lines.any { it.quantity !in 1..99 || !it.product.available || it.options.sugar !in 0..3 ||
                (it.options.large && it.options.medium) || (!it.product.isDrink && it.options != DrinkOptions()) ||
                (!it.product.hasMilk && (it.options.milk != Milk.Regular || it.options.foam != FoamLevel.Regular)) }) return false
        val frozen = lines.map { it.copy(basePrice = it.product.price) }
        val total = frozen.sumOf(CartLine::price)
        editCustomer { customer -> customer.copy(orders = customer.orders.map {
            if (it.id == id) it.copy(lines = frozen, total = total, comment = comment.trim(), earnedPoints = total / 20) else it
        }) }
        return true
    }

    fun completeOrder(id: String) {
        val order = data.customer?.orders?.firstOrNull { it.id == id } ?: return
        if (order.completed || !order.isReady(System.currentTimeMillis())) return
        editCustomer { customer ->
            val advances = customer.welcomeCupSteps < WELCOME_CUP_STEPS && order.total > 0 &&
                order.lines.any { it.product.category == Category.Coffee }
            val steps = customer.welcomeCupSteps + if (advances) 1 else 0
            val welcomeCup = if (advances && steps == WELCOME_CUP_STEPS) 1 else 0
            customer.copy(points = customer.points + order.earnedPoints, cups = customer.cups + welcomeCup, welcomeCupSteps = steps,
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
