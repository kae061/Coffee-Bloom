package kg.coffeebloom.app.ui

import kg.coffeebloom.app.*

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Composable
internal fun OrderEditorScreen(order: Order, onBack: () -> Unit, onSave: (List<CartLine>, String) -> Boolean) {
    var lines by rememberSaveable(order.id, stateSaver = Saver<List<CartLine>, String>(
        save = { Json.encodeToString(it) }, restore = { Json.decodeFromString(it) }
    )) { mutableStateOf(order.lines.map { it.copy(basePrice = null) }) }
    var comment by rememberSaveable(order.id) { mutableStateOf(order.comment) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    fun change(index: Int, line: CartLine) { lines = lines.mapIndexed { i, old -> if (i == index) line else old }; error = null }
    Column(Modifier.fillMaxSize().imePadding()) {
        AltPageHeader("Изменить заказ #${order.number}", onBack)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            item { Quiet("Изменения доступны до готовности локального демо-заказа без списанных бонусов. Итог пересчитывается по текущему меню.") }
            items(lines.size, key = { it }) { index ->
                val line = lines[index]
                Panel {
                    SectionTitle(line.product.name)
                    Quantity(line.quantity, { change(index, line.copy(quantity = it)) })
                    if (line.product.isDrink) {
                        Text("Размер")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(CupSize.entries) { size -> AltChip(size.title, line.options.size == size) {
                                change(index, line.copy(options = line.options.copy(large = size == CupSize.Large, medium = size == CupSize.Medium)))
                            } }
                        }
                        if (line.product.hasMilk) {
                            Text("Молоко")
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(Milk.entries) { milk -> AltChip(milk.title, line.options.milk == milk) {
                                    change(index, line.copy(options = line.options.copy(milk = milk)))
                                } }
                            }
                        }
                        Text("Сироп")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(Syrup.entries) { syrup -> AltChip(syrup.title, line.options.syrup == syrup) {
                                change(index, line.copy(options = line.options.copy(syrup = syrup)))
                            } }
                        }
                    }
                    LabelValue(line.summary, som(line.price))
                }
            }
            item { OutlinedTextField(comment, { comment = it.take(300); error = null }, Modifier.fillMaxWidth(), label = { Text("Комментарий бариста") }) }
        }
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            error?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error) }
            AltButton("Сохранить · ${som(lines.sumOf(CartLine::price))}") {
                if (onSave(lines, comment)) onBack() else error = "Заказ уже готов или позиция недоступна. Вернитесь к деталям заказа."
            }
        }
    }
}
