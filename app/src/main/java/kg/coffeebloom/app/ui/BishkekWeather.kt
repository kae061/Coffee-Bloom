package kg.coffeebloom.app.ui

import kg.coffeebloom.app.*
import androidx.compose.material3.MaterialTheme

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun WeatherRecommendation(temperature: Int?, onProduct: (Product) -> Unit) {
    val product = productById[if (temperature != null && temperature >= 22) "cold_brew" else "cappuccino"]?.takeIf(Product::available) ?: return
    Card(
        onClick = { onProduct(product) },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (temperature == null) "Совет бариста" else "Кофе по погоде", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                Text(product.name, color = MaterialTheme.colorScheme.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (temperature != null) {
                    Text("Бишкек · Open-Meteo", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                }
            }
            if (temperature != null) {
                val degrees = if (temperature > 0) "+$temperature" else temperature.toString()
                Text("$degrees °C", color = MaterialTheme.colorScheme.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Text("→", color = MaterialTheme.colorScheme.primary, fontSize = 22.sp)
        }
    }
}
