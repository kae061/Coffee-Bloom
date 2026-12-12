package kg.coffeebloom.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
internal data class MenuResponse(val currency: String, val items: List<MenuItemDto>)

@Serializable
internal data class MenuItemDto(
    val id: String,
    val name: String,
    val price: Int,
    val available: Boolean,
    val calories: Int? = null,
    val volume: Int,
    @SerialName("large_volume") val largeVolume: Int,
    @SerialName("has_milk") val hasMilk: Boolean,
    @SerialName("allows_beans") val allowsBeans: Boolean,
    val description: String? = null,
    val details: String? = null,
    @SerialName("image_url") val imageUrl: String? = null
)

internal interface CatalogApi {
    @GET("v1/menu")
    suspend fun fetch(@Query("q") query: String? = null): MenuResponse

    @GET("v1/slots")
    suspend fun slots(): SlotsResponse
}

@Serializable
internal data class SlotsResponse(val slots: List<SlotDto>)

@Serializable
internal data class SlotDto(@SerialName("pickup_at") val pickupAt: String, val remaining: Int)

@Serializable
internal data class VenueResponse(val items: List<VenueDto>)

@Serializable
internal data class VenueDto(
    val id: String? = null,
    @SerialName("verified_at") val verifiedAt: String? = null,
    val wifi: Boolean? = null,
    val outlets: Boolean? = null,
    val quiet: Boolean? = null
)

internal interface VenueApi {
    @GET("v1/venue-attributes")
    suspend fun fetch(): VenueResponse
}

@Serializable
internal data class ForecastResponse(val current: CurrentWeather)

@Serializable
internal data class CurrentWeather(@SerialName("temperature_2m") val temperature: Double)

internal interface WeatherApi {
    @GET("v1/forecast?latitude=42.8746&longitude=74.5698&current=temperature_2m")
    suspend fun fetch(): ForecastResponse
}

internal class BloomApiFactory {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .addInterceptor(Interceptor { chain ->
            val response = chain.proceed(chain.request().newBuilder().header("Accept", "application/json").build())
            val body = response.body ?: return@Interceptor response
            val limit = if (response.request.url.encodedPath == "/v1/venue-attributes") 250_000L else 1_000_000L
            body.use {
                if (body.source().request(limit + 1)) throw IOException("Ответ API слишком большой")
                response.newBuilder().body(body.bytes().toResponseBody(body.contentType())).build()
            }
        })
        .build()

    private fun retrofit(origin: String): Retrofit = Retrofit.Builder()
        .baseUrl("${origin.trimEnd('/')}/")
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    fun catalog(origin: String): CatalogApi = retrofit(origin).create(CatalogApi::class.java)
    fun venues(origin: String): VenueApi = retrofit(origin).create(VenueApi::class.java)
    fun weather(): WeatherApi = retrofit("https://api.open-meteo.com").create(WeatherApi::class.java)
}
