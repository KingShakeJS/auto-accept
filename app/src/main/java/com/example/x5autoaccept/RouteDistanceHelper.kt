package com.example.x5autoaccept

import android.Manifest
import android.content.Context
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.HandlerThread
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

data class RouteDistanceResult(
    val distanceKm: Double,
    val usedFallback: Boolean,
)

object RouteDistanceHelper {

    fun calculateDistanceKm(context: Context, address: String): RouteDistanceResult? {
        val courierLocation = getCourierLocation(context) ?: return null
        val shopCoords = getShopCoordinates(context, address) ?: return null
        val routeProfile = AppPrefs.getRouteProfile(context)
        val osrmDistanceKm = getOsrmDistanceKm(
            courierLat = courierLocation.latitude,
            courierLon = courierLocation.longitude,
            shopLat = shopCoords.first,
            shopLon = shopCoords.second,
            routeProfile = routeProfile,
        )
        if (osrmDistanceKm != null) {
            return RouteDistanceResult(distanceKm = osrmDistanceKm, usedFallback = false)
        }

        val results = FloatArray(1)
        Location.distanceBetween(
            courierLocation.latitude,
            courierLocation.longitude,
            shopCoords.first,
            shopCoords.second,
            results,
        )
        val straightKm = results[0].toDouble() / 1000.0
        return RouteDistanceResult(distanceKm = straightKm * 1.35, usedFallback = true)
    }

    private fun getCourierLocation(context: Context): Location? {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        if (!hasLocationPermission(context)) {
            return null
        }

        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        )
        val lastKnown = providers
            .mapNotNull { provider ->
                runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
            }
            .maxByOrNull { it.time }

        if (lastKnown != null) {
            return lastKnown
        }

        return requestSingleLocation(manager, providers)
    }

    private fun requestSingleLocation(manager: LocationManager, providers: List<String>): Location? {
        val availableProviders = providers.filter { provider ->
            runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
        }
        if (availableProviders.isEmpty()) {
            return null
        }

        val latch = CountDownLatch(1)
        var result: Location? = null
        val thread = HandlerThread("x5-location")
        thread.start()
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                result = location
                latch.countDown()
            }

            override fun onProviderDisabled(provider: String) {}
            override fun onProviderEnabled(provider: String) {}

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        }

        try {
            availableProviders.forEach { provider ->
                runCatching {
                    manager.requestLocationUpdates(provider, 0L, 0f, listener, thread.looper)
                }
            }
            latch.await(2, TimeUnit.SECONDS)
        } catch (_: Exception) {
            return result
        } finally {
            runCatching { manager.removeUpdates(listener) }
            thread.quitSafely()
        }

        if (result != null) {
            return result
        }

        return availableProviders
            .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { it.time }
    }

    private fun hasLocationPermission(context: Context): Boolean {
        val fineGranted = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        val coarseGranted = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        return fineGranted || coarseGranted
    }

    private fun getShopCoordinates(context: Context, address: String): Pair<Double, Double>? {
        val cached = AppPrefs.getCachedCoordinates(context, address)
        if (cached != null) {
            return cached
        }

        val fromGeocoder = geocodeWithAndroid(context, address)
        if (fromGeocoder != null) {
            AppPrefs.putCachedCoordinates(context, address, fromGeocoder.first, fromGeocoder.second)
            return fromGeocoder
        }

        val fromNominatim = geocodeWithNominatim(address)
        if (fromNominatim != null) {
            AppPrefs.putCachedCoordinates(context, address, fromNominatim.first, fromNominatim.second)
            return fromNominatim
        }

        return null
    }

    private fun geocodeWithAndroid(context: Context, address: String): Pair<Double, Double>? {
        return runCatching {
            val geocoder = Geocoder(context, Locale.getDefault())
            @Suppress("DEPRECATION")
            val results = geocoder.getFromLocationName(address, 1)
            val first = results?.firstOrNull() ?: return@runCatching null
            Pair(first.latitude, first.longitude)
        }.getOrNull()
    }

    private fun geocodeWithNominatim(address: String): Pair<Double, Double>? {
        return runCatching {
            val encoded = URLEncoder.encode(address, "UTF-8")
            val url = URL("https://nominatim.openstreetmap.org/search?format=json&limit=1&q=$encoded")
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2500
                readTimeout = 2500
                setRequestProperty("User-Agent", "X5AutoAcceptApp/1.0")
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299 || body.isBlank()) {
                    return@runCatching null
                }
                val json = org.json.JSONArray(body)
                val item = json.optJSONObject(0) ?: return@runCatching null
                val lat = item.optString("lat").toDoubleOrNull() ?: return@runCatching null
                val lon = item.optString("lon").toDoubleOrNull() ?: return@runCatching null
                Pair(lat, lon)
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    private fun getOsrmDistanceKm(
        courierLat: Double,
        courierLon: Double,
        shopLat: Double,
        shopLon: Double,
        routeProfile: String,
    ): Double? {
        return runCatching {
            val safeProfile = if (routeProfile == AppPrefs.ROUTE_PROFILE_DRIVING) {
                AppPrefs.ROUTE_PROFILE_DRIVING
            } else {
                AppPrefs.ROUTE_PROFILE_FOOT
            }
            val url = URL(
                "https://router.project-osrm.org/route/v1/$safeProfile/$courierLon,$courierLat;$shopLon,$shopLat?overview=false"
            )
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2500
                readTimeout = 2500
                setRequestProperty("User-Agent", "X5AutoAcceptApp/1.0")
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299 || body.isBlank()) {
                    return@runCatching null
                }
                val root = JSONObject(body)
                val routes = root.optJSONArray("routes") ?: return@runCatching null
                val route = routes.optJSONObject(0) ?: return@runCatching null
                val meters = route.optDouble("distance", Double.NaN)
                if (meters.isNaN()) {
                    return@runCatching null
                }
                meters / 1000.0
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }
}
