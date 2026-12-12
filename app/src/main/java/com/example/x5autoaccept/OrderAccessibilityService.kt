package com.example.x5autoaccept

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

class OrderAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val isProcessing = AtomicBoolean(false)
    private var lastHandledSignature: String? = null
    private var lastHandledAtMs: Long = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val accessibilityEvent = event ?: return
        val eventType = accessibilityEvent.eventType
        if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return
        }

        val packageName = accessibilityEvent.packageName?.toString().orEmpty()
        if (packageName == this.packageName) {
            return
        }

        val context = applicationContext
        if (!AppPrefs.isAutoAcceptEnabled(context)) {
            return
        }

        val root = rootInActiveWindow ?: return
        try {
            handleWindow(root)
        } finally {
            root.recycle()
        }
    }

    override fun onInterrupt() {
        handler.removeCallbacksAndMessages(null)
        isProcessing.set(false)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        isProcessing.set(false)
        super.onDestroy()
    }

    private fun handleWindow(root: AccessibilityNodeInfo) {
        val texts = ArrayList<String>(32)
        collectTexts(root, texts)
        if (texts.isEmpty()) {
            return
        }

        val hasNewOrder = texts.any { it.contains("есть новый заказ", ignoreCase = true) }
        if (!hasNewOrder) {
            return
        }

        val address = extractAddress(texts)
        val signature = buildSignature(address, texts)
        val now = System.currentTimeMillis()
        if (signature == lastHandledSignature && now - lastHandledAtMs < 30_000L) {
            return
        }
        if (!isProcessing.compareAndSet(false, true)) {
            return
        }

        lastHandledSignature = signature
        lastHandledAtMs = now

        val context = applicationContext
        val displayAddress = address.ifBlank { "адрес не распознан" }
        if (AppPrefs.isAcceptAllTestMode(this)) {
            val minDelayMs = (AppPrefs.getMinDelaySec(context) * 1000f).toLong().coerceAtLeast(0L)
            val maxDelayMs = (AppPrefs.getMaxDelaySec(context) * 1000f).toLong().coerceAtLeast(minDelayMs)
            val delayMs = if (maxDelayMs > minDelayMs) {
                Random.nextLong(minDelayMs, maxDelayMs + 1L)
            } else {
                minDelayMs
            }
            handler.postDelayed({
                val clicked = clickAcceptButton()
                if (clicked) {
                    android.util.Log.d("X5AutoAccept", "ТЕСТ (принят): $displayAddress")
                    if (AppPrefs.isAutoLockAfterAction(context)) {
                        handler.postDelayed({
                            lockScreenIfPossible()
                        }, 2000L)
                    }
                } else {
                    android.util.Log.d("X5AutoAccept", "ТЕСТ (не удалось нажать): $displayAddress")
                }
                handler.postDelayed({ isProcessing.set(false) }, 15_000L)
            }, delayMs)
            return
        }

        val minDelayMs = (AppPrefs.getMinDelaySec(context) * 1000f).toLong().coerceAtLeast(0L)
        val maxDelayMs = (AppPrefs.getMaxDelaySec(context) * 1000f).toLong().coerceAtLeast(minDelayMs)
        val delayMs = if (maxDelayMs > minDelayMs) {
            Random.nextLong(minDelayMs, maxDelayMs + 1L)
        } else {
            minDelayMs
        }

        val filterMode = AppPrefs.getFilterMode(context)
        if (filterMode == AppPrefs.FILTER_MODE_DISTANCE) {
            val isBlacklisted = AppPrefs.getBlacklist(context)
                .asSequence()
                .filter { it.isEnabled }
                .any { item -> isAddressMatch(address, item.text) }

            if (isBlacklisted) {
                android.util.Log.d("X5AutoAccept", "Пропущен (Чёрный список): $displayAddress")
                if (AppPrefs.isAutoLockAfterAction(context)) {
                    handler.postDelayed({
                        lockScreenIfPossible()
                    }, 3000L)
                }
                handler.postDelayed({ isProcessing.set(false) }, 15_000L)
                return
            }
            val distanceResult = RouteDistanceHelper.calculateDistanceKm(context, address)
            if (distanceResult == null) {
                android.util.Log.d("X5AutoAccept", "Пропущен (нет гео/маршрута): $displayAddress")
                if (AppPrefs.isAutoLockAfterAction(context)) {
                    handler.postDelayed({
                        lockScreenIfPossible()
                    }, 3000L)
                }
                handler.postDelayed({ isProcessing.set(false) }, 15_000L)
                return
            }

            val maxDistanceKm = AppPrefs.getMaxDistanceKm(context).toDouble()
            val distanceKm = distanceResult.distanceKm
            if (distanceKm <= maxDistanceKm) {
                handler.postDelayed({
                    val clicked = clickAcceptButton()
                    val distanceText = String.format(java.util.Locale.US, "%.2f", distanceKm)
                    val limitText = String.format(java.util.Locale.US, "%.1f", maxDistanceKm)
                    if (clicked) {
                        val suffix = if (distanceResult.usedFallback) " ~" else ""
                        android.util.Log.d("X5AutoAccept", "Принят (путь $distanceText км$suffix <= $limitText км): $displayAddress")
                        if (AppPrefs.isAutoLockAfterAction(context)) {
                            handler.postDelayed({
                                lockScreenIfPossible()
                            }, 2000L)
                        }
                    } else {
                        android.util.Log.d("X5AutoAccept", "Не удалось нажать «Принять»: $displayAddress")
                    }
                    handler.postDelayed({ isProcessing.set(false) }, 15_000L)
                }, delayMs)
            } else {
                val distanceText = String.format(java.util.Locale.US, "%.2f", distanceKm)
                val limitText = String.format(java.util.Locale.US, "%.1f", maxDistanceKm)
                val suffix = if (distanceResult.usedFallback) " ~" else ""
                android.util.Log.d("X5AutoAccept", "Пропущен (путь $distanceText км$suffix > $limitText км): $displayAddress")
                if (AppPrefs.isAutoLockAfterAction(context)) {
                    handler.postDelayed({
                        lockScreenIfPossible()
                    }, 3000L)
                }
                handler.postDelayed({ isProcessing.set(false) }, 15_000L)
            }
            return
        }

        val isMatch = AppPrefs.getAddresses(context)
            .asSequence()
            .filter { it.isEnabled }
            .any { item -> isAddressMatch(address, item.address) }

        if (isMatch) {
            handler.postDelayed({
                val clicked = clickAcceptButton()
                if (clicked) {
                    android.util.Log.d("X5AutoAccept", "Принят: $displayAddress")
                    if (AppPrefs.isAutoLockAfterAction(context)) {
                        handler.postDelayed({
                            lockScreenIfPossible()
                        }, 2000L)
                    }
                } else {
                    android.util.Log.d("X5AutoAccept", "Не удалось нажать «Принять»: $displayAddress")
                }
                handler.postDelayed({ isProcessing.set(false) }, 15_000L)
            }, delayMs)
            return
        }

        android.util.Log.d("X5AutoAccept", "Пропущен (не в белом списке): $displayAddress")
        if (AppPrefs.isAutoLockAfterAction(context)) {
            handler.postDelayed({
                lockScreenIfPossible()
            }, 3000L)
        }
        handler.postDelayed({ isProcessing.set(false) }, 15_000L)
    }

    private fun collectTexts(node: AccessibilityNodeInfo, out: MutableList<String>) {
        val text = node.text?.toString()?.trim().orEmpty()
        if (text.isNotEmpty()) {
            out.add(text)
        }
        val description = node.contentDescription?.toString()?.trim().orEmpty()
        if (description.isNotEmpty() && description != text) {
            out.add(description)
        }
        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            try {
                collectTexts(child, out)
            } finally {
                child.recycle()
            }
        }
    }

    private fun extractAddress(texts: List<String>): String {
        val marker = texts.firstOrNull { text ->
            val lower = text.lowercase()
            lower.contains("по адресу") || lower.contains("направляйтесь в")
        } ?: return ""

        val lower = marker.lowercase()
        val idx = when {
            lower.contains("по адресу") -> lower.indexOf("по адресу") + "по адресу".length
            lower.contains("направляйтесь в") -> lower.indexOf("направляйтесь в") + "направляйтесь в".length
            else -> -1
        }
        val extracted = if (idx >= 0 && idx < marker.length) {
            marker.substring(idx)
        } else {
            marker
        }
        return extracted.trim(' ', ':', '-', '—', '.', ',', '\n', '\t')
    }

    private fun buildSignature(address: String, texts: List<String>): String {
        val normalizedAddress = AppPrefs.normalizeAddress(address)
        if (normalizedAddress.isNotEmpty()) {
            return normalizedAddress
        }
        return AppPrefs.normalizeAddress(texts.take(6).joinToString("|"))
    }

    private fun normalizeAddressTokens(raw: String): Set<String> {
        val noiseWords = setOf(
            "ул", "улица", "пр", "проспект", "наб", "набережная", "пер", "переулок",
            "ш", "шоссе", "д", "дом", "лит", "литера", "г", "спб", "санкт", "петербург", "uds"
        )
        val lowered = raw.lowercase().replace('ё', 'е')
        val noPunctuation = lowered.replace(Regex("[,.:;\"'()\\[\\]{}\\-_/\\\\]"), " ")
        val glued = Regex("(\\d+)\\s*(?:к|корп|корпус|с|стр|строение)\\.?\\s*(\\d+)")
            .replace(noPunctuation) { match ->
                "${match.groupValues[1]}к${match.groupValues[2]}"
            }
        return glued
            .split(Regex("\\s+"))
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filterNot { it in noiseWords }
            .filterNot { it.length == 1 && it[0].isLetter() }
            .toSet()
    }

    private fun isAddressMatch(screenAddress: String, ruleAddress: String): Boolean {
        val screenTokens = normalizeAddressTokens(screenAddress)
        val ruleTokens = normalizeAddressTokens(ruleAddress)
        if (ruleTokens.isEmpty()) {
            return false
        }
        return screenTokens.containsAll(ruleTokens)
    }

    private fun clickAcceptButton(): Boolean {
        val root = rootInActiveWindow ?: return false
        try {
            val queue: ArrayDeque<AccessibilityNodeInfo> = ArrayDeque()
            queue.add(root)
            while (queue.isNotEmpty()) {
                val node = queue.removeFirst()
                val text = node.text?.toString().orEmpty()
                val desc = node.contentDescription?.toString().orEmpty()
                val isAccept = text.equals("Принять", ignoreCase = true) ||
                    text.contains("принять", ignoreCase = true) ||
                    desc.equals("Принять", ignoreCase = true) ||
                    desc.contains("принять", ignoreCase = true)
                if (isAccept && performClick(node)) {
                    return true
                }
                val childCount = node.childCount
                for (index in 0 until childCount) {
                    val child = node.getChild(index) ?: continue
                    queue.addLast(child)
                }
            }
            return false
        } finally {
            runCatching { root.recycle() }
        }
    }

    private fun performClick(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isClickable) {
                val clicked = current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (current !== node) {
                    current.recycle()
                }
                return clicked
            }
            val parent = current.parent
            if (current !== node) {
                current.recycle()
            }
            current = parent
        }
        return false
    }

    private fun lockScreenIfPossible() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        }
    }
}
