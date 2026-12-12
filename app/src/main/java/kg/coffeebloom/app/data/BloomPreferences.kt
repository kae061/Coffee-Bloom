package kg.coffeebloom.app.data

import android.content.Context
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kg.coffeebloom.app.UiDesignMode
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.bloomDataStore by preferencesDataStore(
    name = "bloom_preferences",
    produceMigrations = { context ->
        listOf(
            SharedPreferencesMigration(context, "bloom_settings", setOf("theme", "morning", "orders", "sync")),
            SharedPreferencesMigration(context, "coffee_bloom", setOf("ui_design_bloom_v2", "search_history"))
        )
    }
)

internal enum class BloomTheme(val title: String) { System("Как на устройстве"), Light("Светлая"), Dark("Тёмная") }

internal data class BloomSettings(
    val theme: BloomTheme = BloomTheme.System,
    val morningReminder: Boolean = false,
    val orderReminders: Boolean = false,
    val backgroundSync: Boolean = false,
    val designMode: UiDesignMode = UiDesignMode.EditorialAlt,
    val searchHistory: List<String> = emptyList()
)

internal class BloomPreferences(context: Context) {
    private val store = context.applicationContext.bloomDataStore
    private val theme = stringPreferencesKey("theme")
    private val morning = booleanPreferencesKey("morning")
    private val orders = booleanPreferencesKey("orders")
    private val sync = booleanPreferencesKey("sync")
    private val design = stringPreferencesKey("ui_design_bloom_v2")
    private val search = stringPreferencesKey("search_history")

    val settings = store.data.map { values ->
        BloomSettings(
            runCatching { BloomTheme.valueOf(values[theme].orEmpty()) }.getOrDefault(BloomTheme.System),
            values[morning] ?: false,
            values[orders] ?: false,
            values[sync] ?: false,
            runCatching { UiDesignMode.valueOf(values[design].orEmpty()) }.getOrDefault(UiDesignMode.EditorialAlt),
            history(values)
        )
    }

    private fun history(values: Preferences): List<String> = runCatching {
        Json.decodeFromString<List<String>>(values[search] ?: "[]")
    }.getOrDefault(emptyList())

    suspend fun chooseTheme(value: BloomTheme) { store.edit { it[theme] = value.name } }
    suspend fun setMorning(value: Boolean) { store.edit { it[morning] = value } }
    suspend fun setOrders(value: Boolean) { store.edit { it[orders] = value } }
    suspend fun setSync(value: Boolean) { store.edit { it[sync] = value } }
    suspend fun toggleDesign() {
        store.edit { it[design] = if (it[design] == UiDesignMode.Classic.name) UiDesignMode.EditorialAlt.name else UiDesignMode.Classic.name }
    }
    suspend fun rememberSearch(term: String) {
        store.edit { values ->
            values[search] = Json.encodeToString((listOf(term) + history(values).filterNot { it.equals(term, true) }).take(8))
        }
    }
    suspend fun clearSearchHistory() { store.edit { it.remove(search) } }
}
