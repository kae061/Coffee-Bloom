package kg.coffeebloom.app.data

import android.content.Context
import androidx.room.withTransaction
import kg.coffeebloom.app.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

internal class BloomRepository(context: Context, internal val db: BloomDatabase = BloomDatabase.open(context),
    private val client: PilotOrderClient = PilotOrderClient(context),
    private val apiFactory: BloomApiFactory = BloomApiFactory(),
    private val remoteCatalog: (suspend (String) -> List<RemoteDrink>)? = null
) : BloomStateRepository {
    private val preferences = context.getSharedPreferences("coffee_bloom", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val syncLock = Mutex()
    override val menu = db.dao().watchMenu()
    val orders = db.dao().watchOrders()
    override val lastSync get() = preferences.getLong("last_catalog_sync", 0)

    override suspend fun initialize(): BloomData = db.withTransaction {
        val dao = db.dao()
        if (dao.menu().isEmpty()) {
            val favorites = preferences.getStringSet("favorites", emptySet()).orEmpty()
            dao.upsertMenu(seedProducts.map { it.record(it.id in favorites) })
        }
        val existing = dao.state()
        if (existing == null) {
            // Keep the legacy preference untouched: it remains a recoverable backup.
            val raw = preferences.getString("state", null)
            val legacy = if (raw == null) BloomData() else json.decodeFromString<BloomData>(raw)
            val preserved = legacy.copy(customers = legacy.customers.mapValues { (_, customer) ->
                customer.copy(orders = customer.orders.map { order ->
                    order.copy(lines = order.lines.map { line -> line.copy(basePrice = line.basePrice ?: seedProducts.first { it.id == line.productId }.price) })
                })
            })
            saveInsideTransaction(preserved)
        }
        val base = json.decodeFromString<BloomData>(requireNotNull(dao.state()).payload)
        val grouped = dao.orders().groupBy(OrderRecord::owner)
        base.copy(customers = base.customers.mapValues { (owner, customer) ->
            customer.copy(orders = grouped[owner].orEmpty().map { json.decodeFromString<Order>(it.payload) })
        })
    }

    override suspend fun save(data: BloomData) = db.withTransaction { saveInsideTransaction(data) }

    private suspend fun saveInsideTransaction(data: BloomData) {
        val dao = db.dao()
        val withoutOrders = data.copy(customers = data.customers.mapValues { it.value.copy(orders = emptyList()) })
        dao.putState(StateRecord(payload = json.encodeToString(withoutOrders)))
        dao.clearOrders()
        val orders = data.customers.flatMap { (owner, customer) ->
            customer.orders.mapIndexed { index, order -> OrderRecord(order.id, owner, index, json.encodeToString(order)) }
        }
        dao.putOrders(orders)
        dao.putLines(data.customers.values.flatMap { it.orders }.flatMap { order ->
            order.lines.mapIndexed { index, line -> OrderLineRecord(order.id, index, line.productId, json.encodeToString(line)) }
        })
    }

    override suspend fun setFavorite(id: String, favorite: Boolean) = db.dao().favorite(id, favorite)

    override suspend fun searchCatalog(query: String): List<Product> {
        val origin = client.savedOrigin ?: return emptyList()
        val results = validateMenu(apiFactory.catalog(origin).fetch(query))
        check(client.savedOrigin == origin) { "Адрес сервера изменился" }
        val ids = results.filter(RemoteDrink::available).map(RemoteDrink::id).toSet()
        return db.dao().menu().filter { it.id in ids && it.available }.map(DrinkRecord::product)
    }

    override suspend fun syncCatalog(): Int = syncLock.withLock {
        val origin = client.savedOrigin ?: throw IllegalStateException("Укажите адрес API в настройках")
        val incoming = remoteCatalog?.invoke(origin) ?: validateMenu(apiFactory.catalog(origin).fetch())
        check(client.savedOrigin == origin) { "Адрес сервера изменился. Повторите обновление." }
        db.withTransaction {
            val dao = db.dao()
            val local = dao.menu().associateBy { it.id }
            require(incoming.isNotEmpty()) { "Сервер вернул пустое меню" }
            val updates = incoming.map { remote ->
                val cached = local[remote.id]
                DrinkRecord(remote.id,remote.title,remote.description ?: cached?.description.orEmpty(),
                    remote.details ?: cached?.details.orEmpty(),
                    cached?.category ?: if(remote.volume == 0) Category.Dessert.name else if(remote.allowsBeans) Category.Coffee.name else Category.Cold.name,
                    remote.price,remote.volume,remote.largeVolume,remote.hasMilk,remote.available,
                    cached?.favorite ?: false,remote.calories ?: cached?.calories, remote.imageUrl)
            }
            require(updates.isNotEmpty()) { "Формат каталога не поддерживается" }
            // Retain retired rows for order foreign keys; hide them from the storefront.
            dao.upsertMenu(local.values.map { it.copy(available = false) })
            dao.upsertMenu(updates)
        }
        preferences.edit().putLong("last_catalog_sync", System.currentTimeMillis()).apply()
        incoming.size
    }
}

internal data class RemoteDrink(val id: String, val title: String, val price: Int,
    val available: Boolean, val calories: Int?, val volume: Int = 0, val largeVolume: Int = 0,
    val hasMilk: Boolean = false, val allowsBeans: Boolean = false,
    val description: String? = null, val details: String? = null, val imageUrl: String? = null)

internal fun validateMenu(document: MenuResponse): List<RemoteDrink> {
    require(document.currency == "KGS") { "Валюта меню не поддерживается" }
    require(document.items.size <= 500) { "Слишком много позиций в меню" }
    val ids = mutableSetOf<String>()
    return document.items.map { item ->
        require(item.id.matches(Regex("[A-Za-z0-9_-]{1,100}"))) { "Неверный идентификатор позиции" }
        require(ids.add(item.id)) { "Повторяющиеся позиции в меню" }
        require(item.name.length in 1..120) { "Неверное название позиции" }
        require(item.price in 0..10_000_000 && item.price % 100 == 0) { "Цена меню должна быть в целых сомах" }
        require(item.calories == null || item.calories in 0..5000) { "Неверная калорийность" }
        require(item.volume in 0..2000 && item.largeVolume in item.volume..3000) { "Неверный объём напитка" }
        val image = item.imageUrl?.takeIf {
            it.length <= 2048 && runCatching {
                val uri = java.net.URI(it)
                uri.scheme == "https" && uri.host != null && uri.rawUserInfo == null
            }.getOrDefault(false)
        }
        RemoteDrink(item.id, item.name, item.price / 100, item.available, item.calories,
            item.volume, item.largeVolume, item.hasMilk, item.allowsBeans, item.description, item.details, image)
    }
}
