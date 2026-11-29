package kg.coffeebloom.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.time.Instant

private enum class WorkCafeOption(val key: String, val label: String) {
    Wifi("wifi", "Wi‑Fi"),
    Outlets("outlets", "Розетки"),
    Quiet("quiet", "Тихо");

    val flag get() = 1 shl ordinal
}

internal data class WorkCafeAttributes(
    val wifi: Boolean?,
    val outlets: Boolean?,
    val quiet: Boolean?,
    val verifiedAt: Instant
) {
    private fun value(option: WorkCafeOption): Boolean? = when (option) {
        WorkCafeOption.Wifi -> wifi
        WorkCafeOption.Outlets -> outlets
        WorkCafeOption.Quiet -> quiet
    }

    fun matches(mask: Int): Boolean =
        WorkCafeOption.entries.all { (mask and it.flag) == 0 || value(it) == true }

    fun describe(): String = WorkCafeOption.entries.joinToString(" · ") { option ->
        val description = when (value(option)) {
            true -> "да"
            false -> "нет"
            null -> "неизвестно"
        }
        "${option.label}: $description"
    } + "\nПроверено ${shopDateTime(verifiedAt.toEpochMilli())}"
}

internal enum class WorkCafeStatus { NoServer, Loading, Ready, Unavailable }
internal data class WorkCafeData(
    val status: WorkCafeStatus,
    val byId: Map<String, WorkCafeAttributes> = emptyMap()
)

@Composable
internal fun rememberWorkCafeAttributes(): WorkCafeData {
    val context = LocalContext.current.applicationContext
    val client = (context as BloomApplication).pilotOrders
    val origin = client.savedOrigin
    var data by remember(origin) {
        mutableStateOf(WorkCafeData(if (origin == null) WorkCafeStatus.NoServer else WorkCafeStatus.Loading))
    }
    LaunchedEffect(origin) {
        if (origin == null) return@LaunchedEffect
        data = try {
            WorkCafeData(WorkCafeStatus.Ready, readWorkCafeAttributes(client, origin))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            WorkCafeData(WorkCafeStatus.Unavailable)
        }
    }
    return data
}

@Composable
internal fun WorkCafeFilterControls(
    data: WorkCafeData,
    cafeIds: Set<String>,
    mask: Int,
    onChange: (Int) -> Unit
) {
    val known = remember(data, cafeIds) { data.byId.filterKeys { it in cafeIds }.values }
    if (known.isNotEmpty()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(WorkCafeOption.entries) { option ->
                val selected = (mask and option.flag) != 0
                FilterChip(selected, { onChange(mask xor option.flag) },
                    label = { Text(option.label) }, enabled = selected || known.any { it.matches(option.flag) })
            }
        }
    }
    val message = when (data.status) {
        WorkCafeStatus.NoServer -> "Данные о Wi‑Fi, розетках и шуме появятся после подключения к пилоту."
        WorkCafeStatus.Loading -> "Загружаем условия для работы…"
        WorkCafeStatus.Unavailable -> "Условия для работы сейчас недоступны. Каталог кофеен доступен."
        WorkCafeStatus.Ready -> {
            if (known.isEmpty()) "Подтверждённых данных об условиях для работы пока нет."
            else "Фильтры учитывают только подтверждённые условия."
        }
    }
    Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

internal fun workCafeMapIds(
    statuses: Map<String, CafeHoursStatus>,
    openOnly: Boolean,
    data: WorkCafeData,
    mask: Int
): Set<String>? {
    val activeMask = if (data.byId.keys.any(statuses::containsKey)) mask else 0
    if (!openOnly && activeMask == 0) return null
    return statuses.keys.filterTo(mutableSetOf()) { id ->
        (!openOnly || statuses[id] == CafeHoursStatus.Open) &&
            (activeMask == 0 || data.byId[id]?.matches(activeMask) == true)
    }
}

internal fun cafeHoursSource(snapshot: String): String {
    val date = snapshot.substringBefore(' ')
    return if (date.isBlank()) "Часы работы из каталога OpenStreetMap." else "Часы работы из каталога OpenStreetMap от $date."
}

private suspend fun readWorkCafeAttributes(client: PilotOrderClient, origin: String): Map<String, WorkCafeAttributes> =
    withContext(Dispatchers.IO) {
        require(client.parseOrigin(origin) == origin)
        val url = URI("$origin/v1/venue-attributes").toURL()
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            connection.setRequestProperty("Accept", "application/json")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("Cafe attributes unavailable")
            val payload = connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val text = StringBuilder()
                val buffer = CharArray(4096)
                while (true) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    if (text.length + count > 250_000) throw IOException("Cafe attributes exceed catalog limit")
                    text.append(buffer, 0, count)
                }
                text.toString()
            }
            val records = JSONObject(payload).getJSONArray("items")
            buildMap {
                for (index in 0 until records.length()) {
                    val item = records.optJSONObject(index) ?: continue
                    val id = item.opt("id") as? String ?: continue
                    val verifiedAt = runCatching { Instant.parse(item.getString("verified_at")) }.getOrNull() ?: continue
                    val attributes = WorkCafeAttributes(
                        item.opt("wifi") as? Boolean, item.opt("outlets") as? Boolean, item.opt("quiet") as? Boolean, verifiedAt
                    )
                    put(id, attributes)
                }
            }
        } finally {
            connection.disconnect()
        }
    }
