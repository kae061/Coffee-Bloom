package kg.coffeebloom.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI

internal data class RemoteDrink(val id: String, val title: String, val price: Int,
    val available: Boolean, val calories: Int?, val volume: Int = 0, val largeVolume: Int = 0,
    val hasMilk: Boolean = false, val allowsBeans: Boolean = false,
    val description: String? = null, val details: String? = null)

/** Prices cross the wire in tyiyn and enter the local catalog in whole som. */
internal class CatalogApi(private val origin: String) {
    suspend fun fetch(): List<RemoteDrink> = withContext(Dispatchers.IO) {
        val connection = URI("$origin/v1/menu").toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 10_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            if (connection.responseCode != 200) throw IOException("Сервер меню: ${connection.responseCode}")
            val bytes = connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while(true) {
                    val count = input.read(buffer)
                    if(count < 0) break
                    require(output.size() + count <= 1_000_000) { "Ответ меню слишком большой" }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            val document = JSONObject(bytes.toString(Charsets.UTF_8))
            require(document.getString("currency") == "KGS") { "Валюта меню не поддерживается" }
            val items = document.getJSONArray("items")
            require(items.length() <= 500) { "Слишком много позиций в меню" }
            List(items.length()) { index ->
                val item = items.getJSONObject(index)
                require(item.getString("id").matches(Regex("[A-Za-z0-9_-]{1,100}"))) { "Неверный идентификатор позиции" }
                require(item.getString("name").length in 1..120) { "Неверное название позиции" }
                val price = item.getInt("price")
                require(price in 0..10_000_000 && price % 100 == 0) { "Цена меню должна быть в целых сомах" }
                val calories = if (item.isNull("calories")) null else item.getInt("calories").also { require(it in 0..5000) }
                val volume = item.getInt("volume")
                val largeVolume = item.getInt("large_volume")
                require(volume in 0..2000 && largeVolume in volume..3000) { "Неверный объём напитка" }
                RemoteDrink(item.getString("id"), item.getString("name"), price / 100, item.getBoolean("available"), calories,
                    volume,largeVolume,item.getBoolean("has_milk"),item.getBoolean("allows_beans"),
                    if(item.isNull("description")) null else item.getString("description"),
                    if(item.isNull("details")) null else item.getString("details"))
            }.also { require(it.map(RemoteDrink::id).distinct().size == it.size) { "Повторяющиеся позиции в меню" } }
        } finally { connection.disconnect() }
    }
}
