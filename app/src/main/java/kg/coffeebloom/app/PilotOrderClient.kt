package kg.coffeebloom.app

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.security.NetworkSecurityPolicy
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.time.Instant
import java.util.Locale
import java.util.UUID

internal data class PilotMenuItem(
    val name: String, val price: Int, val available: Boolean, val volume: Int,
    val hasMilk: Boolean, val allowsBeans: Boolean
) {
    fun accepts(line: CartLine): Boolean {
        val options = line.options
        return (volume > 0 || options == DrinkOptions()) &&
            (hasMilk || options.milk == Milk.Regular && options.foam == FoamLevel.Regular) &&
            (allowsBeans || options.beans == CoffeeBeans.House) &&
            options.sugar in 0..3 && line.quantity in 1..99
    }

    fun linePrice(line: CartLine): Int {
        val options = line.options
        val extra = options.size.extra * 100 + options.milk.extra * 100 + options.syrup.extra * 100
        return (price + extra) * line.quantity
    }
}

internal data class PilotSlot(val pickupAt: String, val remaining: Int)
internal data class PilotCatalog(val menu: Map<String, PilotMenuItem>, val slots: List<PilotSlot>)
internal data class PilotOrderLine(val name: String, val quantity: Int, val modifiers: List<String>)

internal data class PilotOrder(
    val id: String,
    val status: String,
    val pickupAt: String,
    val total: Int,
    val lines: List<PilotOrderLine>,
    val arrivalMinutes: Int?,
    val pickupCode: String?,
    val pickupCodeExpiresAt: String?,
    val paymentState: String? = null
) {
    val terminal get() = status in setOf("issued", "rejected", "cancelled")
    val acceptsArrival get() = status in setOf("pending", "accepted", "preparing", "ready")
}

internal data class PilotAttempt(val key: String, val body: String) {
    val pickupAt: String get() = JSONObject(body).getString("pickup_at")

    fun linesMatch(lines: List<CartLine>, comment: String): Boolean {
        val saved = JSONObject(body)
        return saved.getJSONArray("lines").toString() == pilotLines(lines).toString() &&
            saved.optString("comment") == comment.trim()
    }
}

internal data class PilotRecord(val activeId: String? = null, val attempt: PilotAttempt? = null)

internal class PilotOrderError(val status: Int, val detail: String = "") : IOException()

internal class PilotOrderClient(context: Context) {
    private val prefs = context.getSharedPreferences("coffee_bloom_pilot", Context.MODE_PRIVATE)
    private val debug = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val submitLock = Mutex()
    val savedOrigin: String? get() = prefs.getString("origin", null)?.let(::parseOrigin)

    fun hasPendingOrder(): Boolean = savedOrigin?.let(::record)?.let { it.activeId != null || it.attempt != null } == true
    fun isTrackedOrder(id: String): Boolean = savedOrigin?.let(::record)?.activeId == id

    fun observeOrderChanges(onChange: () -> Unit): () -> Unit {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> onChange() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun parseOrigin(input: String): String? {
        val uri = runCatching { URI(input.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        val localHttp = debug && scheme == "http" && host in setOf("localhost", "127.0.0.1", "10.0.2.2") &&
            NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted(host)
        if (scheme != "https" && !localHttp) return null
        if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null ||
            uri.rawPath !in setOf("", "/") || uri.port !in -1..65535 || uri.port == 0) return null
        val defaultPort = if (scheme == "https") 443 else 80
        val port = uri.port.takeUnless { it == -1 || it == defaultPort }
        return "$scheme://$host" + (port?.let { ":$it" } ?: "")
    }

    fun selectOrigin(origin: String) {
        require(parseOrigin(origin) == origin)
        prefs.edit().putString("origin", origin).apply()
    }

    fun record(origin: String): PilotRecord {
        val state = state(origin)
        return PilotRecord(state.text("active_id"), state.optJSONObject("attempt")?.let {
            PilotAttempt(it.getString("key"), it.getString("body"))
        })
    }

    suspend fun catalog(origin: String): PilotCatalog = withContext(Dispatchers.IO) {
        val menuJson = request(origin, "/v1/menu")
        require(menuJson.getString("currency") == "KGS")
        val menu = menuJson.getJSONArray("items").objects().associate { item ->
            item.getString("id") to PilotMenuItem(
                item.getString("name"), item.getInt("price"), item.getBoolean("available"),
                item.getInt("volume"), item.getBoolean("has_milk"), item.getBoolean("allows_beans")
            )
        }
        val slots = request(origin, "/v1/slots").getJSONArray("slots").objects().map {
            PilotSlot(it.getString("pickup_at"), it.getInt("remaining"))
        }
        PilotCatalog(menu, slots)
    }

    suspend fun submit(
        origin: String, lines: List<CartLine>, comment: String, pickupAt: String?
    ): Pair<PilotOrder, Boolean> = submitLock.withLock {
        withContext(Dispatchers.IO) {
            val state = state(origin)
            state.text("active_id")?.let { id ->
                return@withContext readOrder(origin, id, state, minutes = null) to false
            }
            val saved = state.optJSONObject("attempt")
            val attempt = if (saved != null) {
                PilotAttempt(saved.getString("key"), saved.getString("body"))
            } else {
                val body = JSONObject()
                    .put("pickup_at", requireNotNull(pickupAt))
                    .put("lines", pilotLines(lines))
                    .put("comment", comment.trim())
                PilotAttempt(UUID.randomUUID().toString(), body.toString())
            }
            val token = if (saved != null) state.text("token") ?: throw PilotOrderError(401)
                else getOrCreateToken(origin, state)
            if (saved == null) {
                state.put("attempt", JSONObject().put("key", attempt.key).put("body", attempt.body))
                saveState(origin, state)
            }
            val response = try {
                request(origin, "/v1/orders", "POST", token, attempt.body, attempt.key)
            } catch (error: PilotOrderError) {
                // These API errors are returned after the idempotency lookup and before an insert.
                if (error.status == 422 || error.detail in setOf("slot_unavailable", "slot_full", "product_unavailable")) {
                    state.remove("attempt")
                    saveState(origin, state)
                }
                throw error
            }
            val order = response.toPilotOrder()
            state.put("active_id", order.id)
            state.remove("attempt")
            saveState(origin, state)
            order to attempt.linesMatch(lines, comment)
        }
    }

    suspend fun order(origin: String, id: String, minutes: Int? = null): PilotOrder =
        withContext(Dispatchers.IO) { readOrder(origin, id, state(origin), minutes) }

    suspend fun closeTracking(origin: String, id: String): Unit = submitLock.withLock {
        withContext(Dispatchers.IO) {
            val state = state(origin)
            if (state.text("active_id") == id) {
                state.remove("active_id")
                saveState(origin, state)
            }
        }
    }

    suspend fun discardAttempt(origin: String, key: String): Unit = submitLock.withLock {
        withContext(Dispatchers.IO) {
            val state = state(origin)
            if (state.optJSONObject("attempt")?.optString("key") == key) {
                state.remove("attempt")
                saveState(origin, state)
            }
        }
    }

    suspend fun exchangeFirebase(origin: String, idToken: String) = submitLock.withLock {
        withContext(Dispatchers.IO) {
            val state = state(origin)
            val identity = firebaseIdentity(idToken)
            val ownsWork = state.text("active_id") != null || state.optJSONObject("attempt") != null
            if (ownsWork && state.text("firebase_identity") != identity) {
                throw PilotOrderError(409, "active_order_owner")
            }
            val session = request(origin, "/v1/auth/firebase", "POST", body = JSONObject().put("id_token", idToken).toString())
            storeSession(state, session)
            state.put("firebase_identity", identity)
            saveState(origin, state)
        }
    }

    suspend fun registerPush(origin: String, registrationToken: String) = submitLock.withLock {
        withContext(Dispatchers.IO) {
            val state = state(origin)
            val ownsWork = state.text("active_id") != null || state.optJSONObject("attempt") != null
            val token = if (ownsWork) state.text("token") ?: throw PilotOrderError(401)
                else getOrCreateToken(origin, state)
            saveState(origin, state)
            request(origin, "/v1/push/device", "PUT", token, JSONObject().put("token", registrationToken).toString())
            Unit
        }
    }

    suspend fun walletUrl(origin: String): String = withContext(Dispatchers.IO) {
        val token = state(origin).text("token") ?: throw PilotOrderError(401)
        request(origin, "/v1/wallet/pass", token = token).getString("url")
    }

    suspend fun loyaltyPoints(origin: String): Int = withContext(Dispatchers.IO) {
        val token = state(origin).text("token") ?: throw PilotOrderError(401)
        request(origin, "/v1/loyalty", token = token).getInt("points")
    }

    suspend fun sandboxPaymentAvailable(origin: String): Boolean = withContext(Dispatchers.IO) {
        request(origin, "/v1/payments/freedompay/availability").optBoolean("sandbox")
    }

    suspend fun openSandboxPayment(origin: String, id: String): String? = submitLock.withLock {
        withContext(Dispatchers.IO) {
            require(id.matches(orderId))
            val state = state(origin)
            check(state.text("active_id") == id)
            val token = state.text("token") ?: throw PilotOrderError(401)
            val response = request(origin, "/v1/orders/$id/payment-test", "POST", token)
            response.text("url")
        }
    }

    private fun readOrder(origin: String, id: String, state: JSONObject, minutes: Int?): PilotOrder {
        require(id.matches(orderId))
        val token = state.text("token") ?: throw PilotOrderError(401)
        val path = "/v1/orders/$id"
        val response = if (minutes == null) request(origin, path, token = token)
            else request(origin, "$path/arrival", "POST", token, JSONObject().put("minutes", minutes).toString())
        return response.toPilotOrder()
    }

    private fun getOrCreateToken(origin: String, state: JSONObject): String {
        val token = state.text("token")
        val expiry = state.text("token_expiry")?.let(Instant::parse)
        if (token != null && expiry?.isAfter(Instant.now().plusSeconds(30)) == true) return token
        if (state.text("firebase_identity") != null) throw PilotOrderError(401, "firebase_session_expired")
        return storeSession(state, request(origin, "/v1/guest-sessions", "POST"))
    }

    private fun storeSession(state: JSONObject, session: JSONObject): String = session.getString("token").also {
        state.put("token", it)
        state.put("token_expiry", session.getString("expires_at"))
    }

    private fun state(origin: String): JSONObject =
        JSONObject(prefs.getString("server:$origin", null) ?: "{}")

    private fun saveState(origin: String, state: JSONObject) {
        if (!prefs.edit().putString("server:$origin", state.toString()).commit()) {
            throw IOException("Pilot order storage unavailable")
        }
    }

    private fun request(
        origin: String, path: String, method: String = "GET", token: String? = null,
        body: String? = null, key: String? = null
    ): JSONObject {
        require(parseOrigin(origin) == origin)
        val connection = URI(origin + path).toURL().openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.setRequestProperty("Accept", "application/json")
            token?.let {
                require(it.matches(guestToken))
                connection.setRequestProperty("Authorization", "Bearer $it")
            }
            key?.let { connection.setRequestProperty("Idempotency-Key", it) }
            if (body != null) {
                val bytes = body.toByteArray(Charsets.UTF_8)
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(bytes) }
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                val detail = connection.errorStream?.use { runCatching { JSONObject(it.readLimited()).optString("detail") }.getOrDefault("") }.orEmpty()
                throw PilotOrderError(code, detail)
            }
            return if (code == 204) JSONObject()
                else connection.inputStream.use { JSONObject(it.readLimited()) }
        } finally {
            connection.disconnect()
        }
    }
}

private val orderId = Regex("[A-Za-z0-9_-]{1,100}")
private val guestToken = Regex("[A-Za-z0-9_-]{1,256}")

private fun firebaseIdentity(token: String): String {
    val encodedClaims = token.split('.').getOrNull(1) ?: throw PilotOrderError(401)
    val claims = JSONObject(String(Base64.decode(encodedClaims, Base64.URL_SAFE), Charsets.UTF_8))
    val identity = "${claims.getString("iss")}\n${claims.getString("sub")}"
    val hash = MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8))
    return Base64.encodeToString(hash, Base64.URL_SAFE or Base64.NO_WRAP)
}

private fun java.io.InputStream.readLimited(): String {
    val response = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) return response.toString(Charsets.UTF_8.name())
        if (response.size() + count > 1_000_000) throw IOException("Pilot response is too large")
        response.write(buffer, 0, count)
    }
}

private fun JSONArray.objects() = List(length()) { getJSONObject(it) }
private fun JSONObject.text(key: String): String? = if (isNull(key)) null else getString(key)

private fun JSONObject.toPilotOrder(): PilotOrder {
    val id = getString("id")
    require(id.matches(orderId))
    require(getString("currency") == "KGS")
    return PilotOrder(
        id, getString("status"), getString("pickup_at"), getInt("total"),
        getJSONArray("lines").objects().map { line ->
            val modifiers = line.getJSONArray("modifiers")
            PilotOrderLine(line.getString("name"), line.getInt("quantity"), List(modifiers.length()) { modifiers.getString(it) })
        },
        if (isNull("arrival_minutes")) null else getInt("arrival_minutes"),
        text("pickup_code"), text("pickup_code_expires_at"), text("payment_state")
    )
}

private fun pilotLines(lines: List<CartLine>) = JSONArray().apply {
    for (line in lines) {
        val options = line.options
        put(JSONObject().put("product_id", line.productId).put("quantity", line.quantity).put("options",
            JSONObject().put("large", options.large).apply { if(options.medium) put("medium", true) }.put("milk", options.milk.name)
                .put("syrup", options.syrup.name).put("sugar", options.sugar)
                .put("beans", options.beans.name).put("foam", options.foam.name)))
    }
}
