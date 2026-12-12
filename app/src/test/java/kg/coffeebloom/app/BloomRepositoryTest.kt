package kg.coffeebloom.app

import kg.coffeebloom.app.data.BloomRepository
import kg.coffeebloom.app.data.RemoteDrink

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = BloomApplication::class)
class BloomRepositoryTest {
    private lateinit var context: Context
    private lateinit var db: BloomDatabase

    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("coffee_bloom", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("coffee_bloom_pilot", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, BloomDatabase::class.java).build()
        CatalogState.items = seedProducts
    }
    @After fun tearDown() { db.close(); CatalogState.items = seedProducts }

    @Test fun legacyImportPreservesOrdersAndDoesNotRepeatOnReopen() = runBlocking {
        val order = Order("old-order", listOf(CartLine("latte")), 255, 1000)
        val legacy = BloomData(phone = "owner", customers = mapOf("owner" to Customer(orders = listOf(order), points = 42)))
        val prefs = context.getSharedPreferences("coffee_bloom", Context.MODE_PRIVATE)
        val backup = Json.encodeToString(legacy)
        prefs.edit().putString("state", backup).putStringSet("favorites", setOf("latte")).commit()
        val repository = BloomRepository(context, db)
        val loaded = repository.initialize()
        assertEquals(42, loaded.customer!!.points)
        assertEquals("old-order", loaded.customer!!.orders.single().id)
        assertEquals(255, loaded.customer!!.orders.single().lines.single().basePrice)
        assertEquals(backup, prefs.getString("state", null))
        repository.save(loaded.copy(customers = mapOf("owner" to loaded.customer!!.copy(points = 50))))
        assertEquals(50, repository.initialize().customer!!.points)
        assertTrue(db.dao().menu().first { it.id == "latte" }.favorite)
    }

    @Test fun syncUpdatesDatabaseAndFlowWhileKeepingFavoritesAndHistory() = runBlocking {
        val repository = BloomRepository(context, db) {
            listOf(RemoteDrink("latte", "Новый латте", 300, true, 180, 300, 400, true, true))
        }
        repository.initialize()
        repository.setFavorite("latte", true)
        PilotOrderClient(context).selectOrigin("https://coffee.example.com")
        repository.syncCatalog()
        val menu = repository.menu.first()
        val latte = menu.first { it.id == "latte" }
        assertEquals(300, latte.price)
        assertTrue(latte.favorite)
        assertEquals(180, latte.calories)
        assertFalse(menu.first { it.id == "cappuccino" }.available)
        assertTrue(menu.size > 1) // Retired rows remain for past orders.
    }

    @Test fun failedSyncLeavesUsableCachedMenu() = runBlocking {
        val repository = BloomRepository(context, db) { throw java.io.IOException("offline") }
        repository.initialize()
        val before = db.dao().menu()
        PilotOrderClient(context).selectOrigin("https://coffee.example.com")
        assertTrue(runCatching { repository.syncCatalog() }.isFailure)
        assertEquals(before, db.dao().menu())
    }

    @Test fun stateAndOrderLinesSurviveRepositoryRecreation() = runBlocking {
        val repository = BloomRepository(context, db)
        repository.initialize()
        val order = Order("saved", listOf(CartLine("espresso", quantity = 2)), 230, 5000)
        val state = BloomData(phone = "guest", customers = mapOf("guest" to Customer(orders = listOf(order))))
        repository.save(state)
        assertEquals(state, BloomRepository(context, db).initialize())
        assertEquals(1, db.dao().orders().size)
        assertEquals(1, db.openHelper.readableDatabase.query("SELECT * FROM order_lines").use { it.count })
    }
}
