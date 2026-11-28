package kg.coffeebloom.app

import android.os.SystemClock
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlin.math.roundToInt

internal object BishkekWeather {
    private const val ENDPOINT = "https://api.open-meteo.com/v1/forecast" +
        "?latitude=42.8746&longitude=74.5698&current=temperature_2m"
    private const val CACHE_MS = 15 * 60 * 1000L
    private const val RETRY_MS = 60 * 1000L
    private val mutex = Mutex()

    private data class Cached(val temperature: Int?, val expiresAt: Long)
    @Volatile private var cache: Cached? = null

    private fun freshCache(): Cached? = cache?.takeIf { SystemClock.elapsedRealtime() < it.expiresAt }

    fun cachedTemperature(): Int? = freshCache()?.temperature

    suspend fun temperature(): Int? = mutex.withLock {
        freshCache()?.let { return@withLock it.temperature }
        val temperature = withContext(Dispatchers.IO) {
            val connection = URL(ENDPOINT).openConnection() as HttpsURLConnection
            try {
                connection.connectTimeout = 4_000
                connection.readTimeout = 4_000
                connection.inputStream.bufferedReader().use { reader ->
                    JSONObject(reader.readText()).getJSONObject("current")
                        .getDouble("temperature_2m").takeIf(Double::isFinite)?.roundToInt()
                }
            } catch (_: IOException) {
                null
            } catch (_: JSONException) {
                null
            } finally {
                connection.disconnect()
            }
        }
        val duration = if (temperature == null) RETRY_MS else CACHE_MS
        cache = Cached(temperature, SystemClock.elapsedRealtime() + duration)
        temperature
    }
}

@Composable
internal fun WeatherRecommendation(temperature: Int?, onProduct: (Product) -> Unit) {
    val product = productById.getValue(if (temperature != null && temperature >= 22) "cold_brew" else "cappuccino")
    Card(
        onClick = { onProduct(product) },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = PanelColor)
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (temperature == null) "Совет бариста" else "Кофе по погоде", color = Accent, fontSize = 13.sp)
                Text(product.name, color = TextColor, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (temperature != null) {
                    Text("Бишкек · Open-Meteo", color = MutedText, fontSize = 12.sp)
                }
            }
            if (temperature != null) {
                val degrees = if (temperature > 0) "+$temperature" else temperature.toString()
                Text("$degrees °C", color = TextColor, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Text("→", color = Accent, fontSize = 22.sp)
        }
    }
}
