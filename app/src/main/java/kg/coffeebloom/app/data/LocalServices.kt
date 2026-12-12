package kg.coffeebloom.app.data

import android.os.SystemClock
import kg.coffeebloom.app.PilotOrderClient
import kg.coffeebloom.app.ui.WorkCafeAttributes
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import kotlin.math.roundToInt

internal class WeatherRepository(private val api: WeatherApi) {
    private val mutex = Mutex()
    private var lastTemperature: Int? = null
    private var expiresAt = 0L

    suspend fun temperature(): Int? = mutex.withLock {
        if (SystemClock.elapsedRealtime() >= expiresAt) {
            lastTemperature = api.fetch().current.temperature.takeIf(Double::isFinite)?.roundToInt()
            expiresAt = SystemClock.elapsedRealtime() + 15 * 60_000
        }
        lastTemperature
    }
}

internal class VenueRepository(private val factory: BloomApiFactory, private val pilot: PilotOrderClient) {
    suspend fun attributes(origin: String): Map<String, WorkCafeAttributes> {
        require(pilot.parseOrigin(origin) == origin)
        return factory.venues(origin).fetch().items.mapNotNull { item ->
            val id = item.id ?: return@mapNotNull null
            val verifiedAt = runCatching { Instant.parse(item.verifiedAt) }.getOrNull() ?: return@mapNotNull null
            id to WorkCafeAttributes(item.wifi, item.outlets, item.quiet, verifiedAt)
        }.toMap()
    }
}
