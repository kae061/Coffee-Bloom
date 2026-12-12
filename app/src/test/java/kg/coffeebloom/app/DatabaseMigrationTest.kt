package kg.coffeebloom.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = BloomApplication::class)
class DatabaseMigrationTest {
    @Test fun migrationAddsCaloriesWithoutDeletingTheCatalog() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-test.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            old.execSQL("CREATE TABLE drinks (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, description TEXT NOT NULL, details TEXT NOT NULL, category TEXT NOT NULL, price INTEGER NOT NULL, volume INTEGER NOT NULL, largeVolume INTEGER NOT NULL, hasMilk INTEGER NOT NULL, available INTEGER NOT NULL, favorite INTEGER NOT NULL)")
            old.execSQL("CREATE TABLE orders (id TEXT NOT NULL PRIMARY KEY, owner TEXT NOT NULL, position INTEGER NOT NULL, payload TEXT NOT NULL)")
            old.execSQL("CREATE INDEX index_orders_owner ON orders(owner)")
            old.execSQL("CREATE TABLE order_lines (orderId TEXT NOT NULL, position INTEGER NOT NULL, drinkId TEXT NOT NULL, payload TEXT NOT NULL, PRIMARY KEY(orderId, position), FOREIGN KEY(orderId) REFERENCES orders(id) ON DELETE CASCADE, FOREIGN KEY(drinkId) REFERENCES drinks(id))")
            old.execSQL("CREATE INDEX index_order_lines_drinkId ON order_lines(drinkId)")
            old.execSQL("CREATE TABLE app_state (id INTEGER NOT NULL PRIMARY KEY, payload TEXT NOT NULL)")
            old.execSQL("INSERT INTO drinks VALUES ('latte', 'Латте', 'Молоко', 'Описание', 'Coffee', 255, 300, 400, 1, 1, 1)")
            old.version = 1
        }
        val database = Room.databaseBuilder(context, BloomDatabase::class.java, name)
            .addMigrations(BloomDatabase.migration1to2, BloomDatabase.migration2to3).build()
        try {
            val drink = database.dao().menu().single()
            assertEquals("latte", drink.id)
            assertEquals(255, drink.price)
            assertTrue(drink.favorite)
            assertNull(drink.calories)
            assertNull(drink.imageUrl)
            assertEquals(3, database.openHelper.readableDatabase.version)
        } finally { database.close(); context.deleteDatabase(name) }
    }
}
