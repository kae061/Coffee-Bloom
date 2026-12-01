package kg.coffeebloom.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal enum class BloomTheme(val title: String) { System("Как на устройстве"), Light("Светлая"), Dark("Тёмная") }

internal class BloomPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("bloom_settings", Context.MODE_PRIVATE)
    var theme by mutableStateOf(runCatching {
        BloomTheme.valueOf(prefs.getString("theme", "System")!!)
    }.getOrDefault(BloomTheme.System))
        private set
    var morningReminder by mutableStateOf(prefs.getBoolean("morning", false))
        private set
    var orderReminders by mutableStateOf(prefs.getBoolean("orders", false))
        private set
    var backgroundSync by mutableStateOf(prefs.getBoolean("sync", false))
        private set

    fun chooseTheme(value: BloomTheme) { theme = value; prefs.edit().putString("theme", value.name).apply() }
    fun setMorning(value: Boolean) { morningReminder = value; prefs.edit().putBoolean("morning", value).apply() }
    fun setOrders(value: Boolean) { orderReminders = value; prefs.edit().putBoolean("orders", value).apply() }
    fun setSync(value: Boolean) { backgroundSync = value; prefs.edit().putBoolean("sync", value).apply() }
}
