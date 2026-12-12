package kg.coffeebloom.app

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "drinks")
internal data class DrinkRecord(
    @PrimaryKey val id: String,
    val title: String, val description: String, val details: String,
    val category: String, val price: Int, val volume: Int, val largeVolume: Int,
    val hasMilk: Boolean, val available: Boolean = true, val favorite: Boolean = false,
    @ColumnInfo(defaultValue = "NULL") val calories: Int? = null,
    @ColumnInfo(name = "image_url", defaultValue = "NULL") val imageUrl: String? = null
) {
    fun product() = Product(id, title, description, details, Category.valueOf(category), price,
        volume, hasMilk, largeVolume, calories, available, imageUrl)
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
    version = 3, exportSchema = true)
internal abstract class BloomDatabase : RoomDatabase() {
    abstract fun dao(): BloomDao

    companion object {
        val migration1to2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE drinks ADD COLUMN calories INTEGER DEFAULT NULL")
            }
        }
        val migration2to3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE drinks ADD COLUMN image_url TEXT DEFAULT NULL")
            }
        }

        fun open(context: Context) = Room.databaseBuilder(context.applicationContext,
            BloomDatabase::class.java, "coffee-bloom.db")
            .addMigrations(migration1to2, migration2to3).build()
    }
}

internal fun Product.record(favorite: Boolean = false) = DrinkRecord(id, name, description, details,
    category.name, price, volume, largeVolume, hasMilk, available, favorite, calories, imageUrl)
