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
    private const val MAX_LOGS = 15
    private const val DEFAULT_TARGET_PACKAGE = "com.x5.courierapp"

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
