package com.example.x5autoaccept

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class StoreAddress(
    val id: Long,
    val address: String,
    val isEnabled: Boolean,
)

data class AddressItem(
    val id: Long,
    val text: String,
    val isEnabled: Boolean,
)

data class LogEntry(
    val time: String,
    val message: String,
)

object AppPrefs {
    private const val PREFS_NAME = "x5_auto_accept_prefs"
    private const val KEY_ADDRESSES = "addresses"
    private const val KEY_AUTO_ACCEPT_ENABLED = "is_auto_accept_enabled"
    private const val KEY_TARGET_PACKAGE = "target_package"
    private const val KEY_MIN_DELAY_SEC = "min_delay_sec"
    private const val KEY_MAX_DELAY_SEC = "max_delay_sec"
    private const val KEY_AUTO_LOCK_AFTER_ACTION = "auto_lock_after_action"
    private const val KEY_ACCEPT_ALL_TEST_MODE = "accept_all_test_mode"
    private const val KEY_LOGS = "logs"
    private const val KEY_FILTER_MODE = "filterMode"
    private const val KEY_BLACKLIST = "blacklist"
    private const val KEY_MAX_DISTANCE_KM = "maxDistanceKm"
    private const val KEY_ROUTE_PROFILE = "routeProfile"
    private const val KEY_ADDRESS_COORDS_CACHE = "addressCoordsCache"
    private const val MAX_LOGS = 15
    private const val DEFAULT_TARGET_PACKAGE = "com.x5.courierapp"
    const val FILTER_MODE_WHITELIST = "WHITELIST"
    const val FILTER_MODE_DISTANCE = "DISTANCE"
    const val ROUTE_PROFILE_FOOT = "foot"
    const val ROUTE_PROFILE_DRIVING = "driving"

    private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun isAutoAcceptEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_AUTO_ACCEPT_ENABLED, false)
    }

    @Synchronized
    fun setAutoAcceptEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_ACCEPT_ENABLED, enabled).apply()
    }

    @Synchronized
    fun getTargetPackage(context: Context): String {
        val stored = prefs(context).getString(KEY_TARGET_PACKAGE, null)
        if (stored.isNullOrBlank()) {
            return DEFAULT_TARGET_PACKAGE
        }
        return stored.trim()
    }

    @Synchronized
    fun setTargetPackage(context: Context, value: String) {
        val normalized = value.trim().ifBlank { DEFAULT_TARGET_PACKAGE }
        prefs(context).edit().putString(KEY_TARGET_PACKAGE, normalized).apply()
    }

    @Synchronized
    fun getMinDelaySec(context: Context): Float {
        return prefs(context).getFloat(KEY_MIN_DELAY_SEC, 2.0f)
    }

    @Synchronized
    fun getMaxDelaySec(context: Context): Float {
        return prefs(context).getFloat(KEY_MAX_DELAY_SEC, 4.0f)
    }

    @Synchronized
    fun setDelayRange(context: Context, minSec: Float, maxSec: Float) {
        val minValue = minSec.coerceIn(0f, 60f)
        val maxValue = maxSec.coerceIn(minValue, 60f)
        prefs(context).edit()
            .putFloat(KEY_MIN_DELAY_SEC, minValue)
            .putFloat(KEY_MAX_DELAY_SEC, maxValue)
            .apply()
    }

    @Synchronized
    fun isAutoLockAfterAction(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_AUTO_LOCK_AFTER_ACTION, false)
    }

    @Synchronized
    fun setAutoLockAfterAction(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_LOCK_AFTER_ACTION, enabled).apply()
    }

    @Synchronized
    fun isAcceptAllTestMode(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_ACCEPT_ALL_TEST_MODE, false)
    }

    @Synchronized
    fun setAcceptAllTestMode(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ACCEPT_ALL_TEST_MODE, enabled).apply()
    }

    @Synchronized
    fun getFilterMode(context: Context): String {
        val mode = prefs(context).getString(KEY_FILTER_MODE, FILTER_MODE_WHITELIST).orEmpty()
        return if (mode == FILTER_MODE_DISTANCE) FILTER_MODE_DISTANCE else FILTER_MODE_WHITELIST
    }

    @Synchronized
    fun setFilterMode(context: Context, mode: String) {
        val normalized = if (mode == FILTER_MODE_DISTANCE) FILTER_MODE_DISTANCE else FILTER_MODE_WHITELIST
        prefs(context).edit().putString(KEY_FILTER_MODE, normalized).apply()
    }

    @Synchronized
    fun getMaxDistanceKm(context: Context): Float {
        return prefs(context).getFloat(KEY_MAX_DISTANCE_KM, 1.5f).coerceIn(0.1f, 100f)
    }

    @Synchronized
    fun setMaxDistanceKm(context: Context, value: Float) {
        prefs(context).edit().putFloat(KEY_MAX_DISTANCE_KM, value.coerceIn(0.1f, 100f)).apply()
    }

    @Synchronized
    fun getRouteProfile(context: Context): String {
        val profile = prefs(context).getString(KEY_ROUTE_PROFILE, ROUTE_PROFILE_FOOT).orEmpty()
        return if (profile == ROUTE_PROFILE_DRIVING) ROUTE_PROFILE_DRIVING else ROUTE_PROFILE_FOOT
    }

    @Synchronized
    fun setRouteProfile(context: Context, profile: String) {
        val normalized = if (profile == ROUTE_PROFILE_DRIVING) ROUTE_PROFILE_DRIVING else ROUTE_PROFILE_FOOT
        prefs(context).edit().putString(KEY_ROUTE_PROFILE, normalized).apply()
    }

    @Synchronized
    fun getBlacklist(context: Context): List<AddressItem> {
        val raw = prefs(context).getString(KEY_BLACKLIST, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val text = item.optString("text").trim()
                    if (text.isEmpty()) {
                        continue
                    }
                    add(
                        AddressItem(
                            id = item.optLong("id", System.currentTimeMillis() + index),
                            text = text,
                            isEnabled = item.optBoolean("isEnabled", true),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun addBlacklistItem(context: Context, text: String): List<AddressItem> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return getBlacklist(context)
        }
        val updated = getBlacklist(context) + AddressItem(
            id = System.currentTimeMillis(),
            text = trimmed,
            isEnabled = true,
        )
        saveBlacklist(context, updated)
        return updated
    }

    @Synchronized
    fun updateBlacklistItemEnabled(context: Context, id: Long, isEnabled: Boolean): List<AddressItem> {
        val updated = getBlacklist(context).map { item ->
            if (item.id == id) item.copy(isEnabled = isEnabled) else item
        }
        saveBlacklist(context, updated)
        return updated
    }

    @Synchronized
    fun removeBlacklistItem(context: Context, id: Long): List<AddressItem> {
        val updated = getBlacklist(context).filterNot { it.id == id }
        saveBlacklist(context, updated)
        return updated
    }

    private fun saveBlacklist(context: Context, items: List<AddressItem>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("text", item.text)
                    .put("isEnabled", item.isEnabled)
            )
        }
        prefs(context).edit().putString(KEY_BLACKLIST, array.toString()).apply()
    }

    @Synchronized
    fun getCachedCoordinates(context: Context, address: String): Pair<Double, Double>? {
        val key = normalizeAddress(address)
        if (key.isEmpty()) {
            return null
        }
        val raw = prefs(context).getString(KEY_ADDRESS_COORDS_CACHE, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val item = root.optJSONObject(key) ?: return@runCatching null
            val lat = item.optDouble("lat", Double.NaN)
            val lon = item.optDouble("lon", Double.NaN)
            if (lat.isNaN() || lon.isNaN()) {
                null
            } else {
                Pair(lat, lon)
            }
        }.getOrNull()
    }

    @Synchronized
    fun putCachedCoordinates(context: Context, address: String, lat: Double, lon: Double) {
        val key = normalizeAddress(address)
        if (key.isEmpty()) {
            return
        }
        val raw = prefs(context).getString(KEY_ADDRESS_COORDS_CACHE, null)
        val root = runCatching { if (raw.isNullOrBlank()) JSONObject() else JSONObject(raw) }
            .getOrDefault(JSONObject())
        root.put(key, JSONObject().put("lat", lat).put("lon", lon))
        prefs(context).edit().putString(KEY_ADDRESS_COORDS_CACHE, root.toString()).apply()
    }

    @Synchronized
    fun getAddresses(context: Context): List<StoreAddress> {
        val raw = prefs(context).getString(KEY_ADDRESSES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val address = item.optString("address").trim()
                    if (address.isEmpty()) {
                        continue
                    }
                    add(
                        StoreAddress(
                            id = item.optLong("id", System.currentTimeMillis() + index),
                            address = address,
                            isEnabled = item.optBoolean("isEnabled", true),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun addAddress(context: Context, address: String): List<StoreAddress> {
        val trimmed = address.trim()
        if (trimmed.isEmpty()) {
            return getAddresses(context)
        }
        val updated = getAddresses(context) + StoreAddress(
            id = System.currentTimeMillis(),
            address = trimmed,
            isEnabled = true,
        )
        saveAddresses(context, updated)
        return updated
    }

    @Synchronized
    fun updateAddressEnabled(context: Context, id: Long, isEnabled: Boolean): List<StoreAddress> {
        val updated = getAddresses(context).map { item ->
            if (item.id == id) {
                item.copy(isEnabled = isEnabled)
            } else {
                item
            }
        }
        saveAddresses(context, updated)
        return updated
    }

    @Synchronized
    fun removeAddress(context: Context, id: Long): List<StoreAddress> {
        val updated = getAddresses(context).filterNot { it.id == id }
        saveAddresses(context, updated)
        return updated
    }

    private fun saveAddresses(context: Context, addresses: List<StoreAddress>) {
        val array = JSONArray()
        addresses.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("address", item.address)
                    .put("isEnabled", item.isEnabled)
            )
        }
        prefs(context).edit().putString(KEY_ADDRESSES, array.toString()).apply()
    }

    @Synchronized
    fun getLogs(context: Context): List<LogEntry> {
        val raw = prefs(context).getString(KEY_LOGS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val message = item.optString("message").trim()
                    if (message.isEmpty()) {
                        continue
                    }
                    add(
                        LogEntry(
                            time = item.optString("time", "--:--:--"),
                            message = message,
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun appendLog(context: Context, message: String) {
        val entry = LogEntry(
            time = LocalTime.now().format(timeFormatter),
            message = message,
        )
        val updated = (listOf(entry) + getLogs(context)).take(MAX_LOGS)
        val array = JSONArray()
        updated.forEach { item ->
            array.put(
                JSONObject()
                    .put("time", item.time)
                    .put("message", item.message)
            )
        }
        prefs(context).edit().putString(KEY_LOGS, array.toString()).apply()
    }

    @Synchronized
    fun clearLogs(context: Context) {
        prefs(context).edit().putString(KEY_LOGS, "[]").apply()
    }

    fun normalizeAddress(value: String): String {
        return value.lowercase()
            .replace('ё', 'е')
            .replace('.', ' ')
            .replace(',', ' ')
            .replace(';', ' ')
            .replace(':', ' ')
            .replace('\n', ' ')
            .replace('\t', ' ')
            .trim()
            .replace(Regex("\\s+"), " ")
    }
}
