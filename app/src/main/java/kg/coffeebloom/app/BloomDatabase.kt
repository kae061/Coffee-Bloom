package kg.coffeebloom.app

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(tableName = "drinks")
internal data class DrinkRecord(
    @PrimaryKey val id: String,
    val title: String, val description: String, val details: String,
    val category: String, val price: Int, val volume: Int, val largeVolume: Int,
    val hasMilk: Boolean, val available: Boolean = true, val favorite: Boolean = false,
    @ColumnInfo(defaultValue = "NULL") val calories: Int? = null
) {
    fun product() = Product(id, title, description, details, Category.valueOf(category), price,
        volume, hasMilk, largeVolume, calories, available)
}

@Entity(tableName = "orders", indices = [Index("owner")])
internal data class OrderRecord(@PrimaryKey val id: String, val owner: String, val position: Int, val payload: String)

@Entity(tableName = "order_lines", primaryKeys = ["orderId", "position"],
    foreignKeys = [ForeignKey(entity = OrderRecord::class, parentColumns = ["id"], childColumns = ["orderId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = DrinkRecord::class, parentColumns = ["id"], childColumns = ["drinkId"])],
    indices = [Index("drinkId")])
internal data class OrderLineRecord(val orderId: String, val position: Int, val drinkId: String, val payload: String)

@Entity(tableName = "app_state")
internal data class StateRecord(@PrimaryKey val id: Int = 1, val payload: String)

@Dao
internal interface BloomDao {
    @Query("SELECT * FROM drinks ORDER BY rowid") fun watchMenu(): Flow<List<DrinkRecord>>
    @Query("SELECT * FROM drinks ORDER BY rowid") suspend fun menu(): List<DrinkRecord>
    @Upsert suspend fun upsertMenu(items: List<DrinkRecord>)
    @Query("UPDATE drinks SET favorite = :value WHERE id = :id") suspend fun favorite(id: String, value: Boolean)
    @Query("SELECT * FROM app_state WHERE id = 1") suspend fun state(): StateRecord?
    @Upsert suspend fun putState(state: StateRecord)
    @Query("SELECT * FROM orders ORDER BY position") suspend fun orders(): List<OrderRecord>
    @Query("SELECT * FROM orders ORDER BY position") fun watchOrders(): Flow<List<OrderRecord>>
    @Query("DELETE FROM orders") suspend fun clearOrders()
    @Insert suspend fun putOrders(orders: List<OrderRecord>)
    @Insert suspend fun putLines(lines: List<OrderLineRecord>)
}

@Database(entities = [DrinkRecord::class, OrderRecord::class, OrderLineRecord::class, StateRecord::class],
    version = 2, exportSchema = true)
internal abstract class BloomDatabase : RoomDatabase() {
    abstract fun dao(): BloomDao

    companion object {
        val migration1to2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE drinks ADD COLUMN calories INTEGER DEFAULT NULL")
            }
        }
        fun open(context: Context) = Room.databaseBuilder(context.applicationContext,
            BloomDatabase::class.java, "coffee-bloom.db")
            .addMigrations(migration1to2).build()
    }
}

internal fun Product.record(favorite: Boolean = false) = DrinkRecord(id, name, description, details,
    category.name, price, volume, largeVolume, hasMilk, available, favorite, calories)

internal class BloomRepository(context: Context, internal val db: BloomDatabase = BloomDatabase.open(context),
    private val remoteCatalog: suspend (String) -> List<RemoteDrink> = { CatalogApi(it).fetch() }) {
    private val preferences = context.getSharedPreferences("coffee_bloom", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val client = PilotOrderClient(context)
    private val syncLock = Mutex()
    val menu = db.dao().watchMenu()
    val orders = db.dao().watchOrders()
    val lastSync get() = preferences.getLong("last_catalog_sync", 0)

    suspend fun initialize(): BloomData = db.withTransaction {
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

    suspend fun save(data: BloomData) = db.withTransaction { saveInsideTransaction(data) }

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

    suspend fun setFavorite(id: String, favorite: Boolean) = db.dao().favorite(id, favorite)

    suspend fun syncCatalog(): Int = syncLock.withLock {
        val origin = client.savedOrigin ?: throw IllegalStateException("Укажите адрес API в настройках")
        val incoming = remoteCatalog(origin)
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
                    cached?.favorite ?: false,remote.calories ?: cached?.calories)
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
