package com.example.x5autoaccept

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.x5autoaccept.ui.theme.X5AutoAcceptTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            X5AutoAcceptTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    MainScreen(modifier = Modifier.padding(innerPadding))
                }
            }
        }
    }
}

@Composable
private fun MainScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isAutoAcceptEnabled by remember { mutableStateOf(AppPrefs.isAutoAcceptEnabled(context)) }
    var targetPackage by remember { mutableStateOf(AppPrefs.getTargetPackage(context)) }
    var minDelayInput by remember { mutableStateOf(formatDelay(AppPrefs.getMinDelaySec(context))) }
    var maxDelayInput by remember { mutableStateOf(formatDelay(AppPrefs.getMaxDelaySec(context))) }
    var autoLockAfterAction by remember { mutableStateOf(AppPrefs.isAutoLockAfterAction(context)) }
    var acceptAllTestMode by remember { mutableStateOf(AppPrefs.isAcceptAllTestMode(context)) }
    var newAddress by remember { mutableStateOf("") }
    var addresses by remember { mutableStateOf(AppPrefs.getAddresses(context)) }
    var logs by remember { mutableStateOf(AppPrefs.getLogs(context)) }
    var accessibilityEnabled by remember { mutableStateOf(isAccessibilityServiceEnabled(context)) }
    var notificationEnabled by remember { mutableStateOf(isNotificationListenerEnabled(context)) }

    fun refreshState() {
        isAutoAcceptEnabled = AppPrefs.isAutoAcceptEnabled(context)
        targetPackage = AppPrefs.getTargetPackage(context)
        minDelayInput = formatDelay(AppPrefs.getMinDelaySec(context))
        maxDelayInput = formatDelay(AppPrefs.getMaxDelaySec(context))
        autoLockAfterAction = AppPrefs.isAutoLockAfterAction(context)
        acceptAllTestMode = AppPrefs.isAcceptAllTestMode(context)
        addresses = AppPrefs.getAddresses(context)
        logs = AppPrefs.getLogs(context)
        accessibilityEnabled = isAccessibilityServiceEnabled(context)
        notificationEnabled = isNotificationListenerEnabled(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "X5 AutoAccept",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Легкий фоновый помощник для принятия заказов",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "Разрешения и статус", style = MaterialTheme.typography.titleMedium)
                    StatusRow(
                        title = "AccessibilityService",
                        enabled = accessibilityEnabled,
                        buttonText = "Настройки Accessibility",
                        onClick = {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                    )
                    StatusRow(
                        title = "Доступ к уведомлениям",
                        enabled = notificationEnabled,
                        buttonText = "Доступ к уведомлениям",
                        onClick = {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        }
                    )
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "Автоприем заказов", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (isAutoAcceptEnabled) "Включен" else "Выключен",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Switch(
                            checked = isAutoAcceptEnabled,
                            onCheckedChange = { checked ->
                                isAutoAcceptEnabled = checked
                                AppPrefs.setAutoAcceptEnabled(context, checked)
                                logs = AppPrefs.getLogs(context)
                            }
                        )
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "Настройки", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = targetPackage,
                        onValueChange = { targetPackage = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Пакет приложения X5") },
                        placeholder = { Text("например, ru.x5.courier") },
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            AppPrefs.setTargetPackage(context, targetPackage)
                            targetPackage = AppPrefs.getTargetPackage(context)
                        }) {
                            Text("Сохранить")
                        }
                        TextButton(onClick = {
                            AppPrefs.setTargetPackage(context, "com.x5.courierapp")
                            targetPackage = AppPrefs.getTargetPackage(context)
                        }) {
                            Text("По умолчанию")
                        }
                    }

                    Text(text = "Задержка клика (сек)")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("от")
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedTextField(
                            value = minDelayInput,
                            onValueChange = { minDelayInput = sanitizeDecimalInput(it) },
                            modifier = Modifier.width(88.dp),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("до")
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedTextField(
                            value = maxDelayInput,
                            onValueChange = { maxDelayInput = sanitizeDecimalInput(it) },
                            modifier = Modifier.width(88.dp),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("сек")
                    }
                    OutlinedButton(onClick = {
                        val minDelay = parseDelay(minDelayInput, AppPrefs.getMinDelaySec(context))
                        val maxDelay = parseDelay(maxDelayInput, AppPrefs.getMaxDelaySec(context))
                        AppPrefs.setDelayRange(context, minDelay, maxDelay)
                        minDelayInput = formatDelay(AppPrefs.getMinDelaySec(context))
                        maxDelayInput = formatDelay(AppPrefs.getMaxDelaySec(context))
                    }) {
                        Text("Сохранить задержку")
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = autoLockAfterAction,
                            onCheckedChange = { checked ->
                                autoLockAfterAction = checked
                                AppPrefs.setAutoLockAfterAction(context, checked)
                            }
                        )
                        Text("Блокировать экран обратно после проверки")
                    }

                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Тест: принимать любые заказы (игнорировать адреса)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Временный режим для проверки автоклика",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Switch(
                            checked = acceptAllTestMode,
                            onCheckedChange = { checked ->
                                acceptAllTestMode = checked
                                AppPrefs.setAcceptAllTestMode(context, checked)
                            }
                        )
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "Белый список адресов", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newAddress,
                            onValueChange = { newAddress = it },
                            modifier = Modifier.weight(1f),
                            label = { Text("Адрес магазина") },
                            singleLine = true
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = {
                            val trimmed = newAddress.trim()
                            if (trimmed.isNotEmpty()) {
                                addresses = AppPrefs.addAddress(context, trimmed)
                                newAddress = ""
                            }
                        }) {
                            Text("Добавить")
                        }
                    }
                }
            }
        }

        items(addresses, key = { it.id }) { address ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = address.isEnabled,
                        onCheckedChange = { checked ->
                            addresses = AppPrefs.updateAddressEnabled(context, address.id, checked)
                        }
                    )
                    Text(
                        text = address.address,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    )
                    TextButton(onClick = {
                        addresses = AppPrefs.removeAddress(context, address.id)
                    }) {
                        Text("Удалить")
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Журнал событий",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            AppPrefs.clearLogs(context)
                            logs = emptyList()
                        }) {
                            Text("Очистить")
                        }
                    }
                    if (logs.isEmpty()) {
                        Text("Пока пусто", style = MaterialTheme.typography.bodySmall)
                    } else {
                        logs.forEach { entry ->
                            Text(
                                text = "${entry.time} — ${entry.message}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Подсказка: оставьте пакет пустым, если не знаете точное имя. Тогда сервис будет реагировать на пакеты X5/Пятёрочка или текст «новый заказ».",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun StatusRow(
    title: String,
    enabled: Boolean,
    buttonText: String,
    onClick: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(text = title, modifier = Modifier.weight(1f))
            Text(
                text = if (enabled) "Вкл" else "Выкл",
                color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.SemiBold
            )
        }
        OutlinedButton(onClick = onClick) {
            Text(buttonText)
        }
    }
}

private fun sanitizeDecimalInput(value: String): String {
    val filtered = value.filter { it.isDigit() || it == '.' || it == ',' }.replace(',', '.')
    val firstDot = filtered.indexOf('.')
    if (firstDot < 0) {
        return filtered
    }
    val before = filtered.substring(0, firstDot + 1)
    val after = filtered.substring(firstDot + 1).replace(".", "")
    return before + after
}

private fun parseDelay(value: String, fallback: Float): Float {
    return value.toFloatOrNull() ?: fallback
}

private fun formatDelay(value: Float): String {
    return if (value % 1f == 0f) value.toInt().toString() else String.format("%.1f", value)
}

private fun isAccessibilityServiceEnabled(context: Context): Boolean {
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    val expected = ComponentName(context, OrderAccessibilityService::class.java).flattenToString()
    return TextUtils.SimpleStringSplitter(':').apply { setString(enabledServices) }.any { component ->
        component.equals(expected, ignoreCase = true) ||
            component.contains(context.packageName) && component.contains(OrderAccessibilityService::class.java.simpleName)
    }
}

private fun isNotificationListenerEnabled(context: Context): Boolean {
    val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(context)
    return enabledPackages.contains(context.packageName)
}
