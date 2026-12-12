package kg.coffeebloom.app.ui

import kg.coffeebloom.app.*

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

// Only include bases that the catalog describes explicitly.
private val nonCoffeeBases = setOf("matcha")
private val nonMilkBases = setOf("tonic", "espresso", "americano", "filter_coffee", "cold_brew")

internal data class MenuPreferences(
    val priceCeiling: String = "",
    val noCoffeeBase: Boolean = false,
    val noMilkBase: Boolean = false,
    val noSweetAdditions: Boolean = false
) {
    val count get() = listOf(priceCeiling.isNotEmpty(), noCoffeeBase, noMilkBase, noSweetAdditions).count { it }

    fun matches(product: Product): Boolean {
        val maxPrice = priceCeiling.toIntOrNull()
        return (maxPrice == null || product.price <= maxPrice) &&
            (!noCoffeeBase || product.id in nonCoffeeBases) &&
            (!noMilkBase || !product.hasMilk && product.id in nonMilkBases) &&
            (!noSweetAdditions || product.isDrink && defaultDrinkOptionsOmitSweetAdditions)
    }

    companion object {
        private val defaultDrinkOptionsOmitSweetAdditions = DrinkOptions().let {
            it.syrup == Syrup.None && it.sugar == 0
        }

        val saver: Saver<MenuPreferences, Any> = listSaver(
            save = { listOf(it.priceCeiling, it.noCoffeeBase, it.noMilkBase, it.noSweetAdditions) },
            restore = { MenuPreferences(it[0] as String, it[1] as Boolean, it[2] as Boolean, it[3] as Boolean) }
        )
    }
}

@Composable
internal fun MenuPreferenceFields(preferences: MenuPreferences, onChange: (MenuPreferences) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = preferences.priceCeiling,
            onValueChange = { price ->
                if (price.length <= 9 && price.all { it in '0'..'9' }) {
                    onChange(preferences.copy(priceCeiling = price))
                }
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Цена до, сом") },
            supportingText = { Text("Базовая цена одной порции") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true
        )
        FilterChip(preferences.noCoffeeBase, { onChange(preferences.copy(noCoffeeBase = !preferences.noCoffeeBase)) },
            label = { Text("Без кофейной основы") })
        if (preferences.noCoffeeBase) MenuPreferenceNote("Матча может содержать кофеин.")
        FilterChip(preferences.noMilkBase, { onChange(preferences.copy(noMilkBase = !preferences.noMilkBase)) },
            label = { Text("Без молока в основе") })
        if (preferences.noMilkBase) MenuPreferenceNote("По описанию напитка в меню. Уточните состав и аллергены у бариста.")
        FilterChip(preferences.noSweetAdditions, { onChange(preferences.copy(noSweetAdditions = !preferences.noSweetAdditions)) },
            label = { Text("Можно без добавок сахара и сиропа") })
        if (preferences.noSweetAdditions) MenuPreferenceNote("При настройке напитка. Сахар может входить в готовые ингредиенты.")
    }
}

@Composable
private fun MenuPreferenceNote(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}
