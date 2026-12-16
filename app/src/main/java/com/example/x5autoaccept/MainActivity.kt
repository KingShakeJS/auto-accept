package com.example.x5autoaccept

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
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
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.x5autoaccept.ui.theme.X5AutoAcceptTheme

private enum class Screen {
    MAIN,
    WHITELIST,
    BLACKLIST,
}

private data class AddressListEntry(
    val id: Long,
    val text: String,
    val isEnabled: Boolean,
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        getSharedPreferences("x5_auto_accept_prefs", MODE_PRIVATE).edit().remove("logs").apply()
        enableEdgeToEdge()
        setContent {
            val context = this
            val systemDarkTheme = isSystemInDarkTheme()
            var isDarkTheme by remember {
                mutableStateOf(
                    if (AppPrefs.hasDarkThemePreference(context)) AppPrefs.isDarkTheme(context) else systemDarkTheme
                )
            }
            X5AutoAcceptTheme(darkTheme = isDarkTheme) {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.background
                ) { innerPadding ->
                    MainScreen(
                        modifier = Modifier.padding(innerPadding),
                        isDarkTheme = isDarkTheme,
                        onToggleTheme = {
                            val next = !isDarkTheme
                            isDarkTheme = next
                            AppPrefs.setDarkTheme(context, next)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MainScreen(
    modifier: Modifier = Modifier,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var currentScreen by remember { mutableStateOf(Screen.MAIN) }
    var isAutoAcceptEnabled by remember { mutableStateOf(AppPrefs.isAutoAcceptEnabled(context)) }
    var delayRange by remember {
        mutableStateOf(
            roundDelaySec(AppPrefs.getMinDelaySec(context))..roundDelaySec(AppPrefs.getMaxDelaySec(context))
        )
    }
    var autoLockAfterAction by remember { mutableStateOf(AppPrefs.isAutoLockAfterAction(context)) }
    var acceptAllTestMode by remember { mutableStateOf(AppPrefs.isAcceptAllTestMode(context)) }
    var filterMode by remember { mutableStateOf(AppPrefs.getFilterMode(context)) }
    var maxDistanceInput by remember { mutableStateOf(formatDistance(AppPrefs.getMaxDistanceKm(context))) }
    var addresses by remember { mutableStateOf(AppPrefs.getAddresses(context)) }
    var blacklist by remember { mutableStateOf(AppPrefs.getBlacklist(context)) }
    var accessibilityEnabled by remember { mutableStateOf(isAccessibilityServiceEnabled(context)) }
    var notificationEnabled by remember { mutableStateOf(isNotificationListenerEnabled(context)) }
    var fineLocationGranted by remember { mutableStateOf(hasFineLocationPermission(context)) }
    var backgroundLocationGranted by remember { mutableStateOf(hasBackgroundLocationPermission(context)) }
    var permissionsExpanded by remember { mutableStateOf(false) }
    var soundOnAccept by remember { mutableStateOf(AppPrefs.isSoundOnAccept(context)) }
    var soundType by remember { mutableStateOf(AppPrefs.getSoundType(context)) }
    var customSoundName by remember { mutableStateOf(AppPrefs.getCustomSoundName(context)) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        fineLocationGranted = hasFineLocationPermission(context)
        backgroundLocationGranted = hasBackgroundLocationPermission(context)
    }
    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val pickedUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            if (pickedUri != null) {
                val title = RingtoneManager.getRingtone(context, pickedUri)?.getTitle(context).orEmpty().ifBlank { "Своя мелодия" }
                AppPrefs.setCustomSoundUri(context, pickedUri.toString())
                AppPrefs.setCustomSoundName(context, title)
                AppPrefs.setSoundType(context, AppPrefs.SOUND_TYPE_CUSTOM_URI)
                customSoundName = title
                soundType = AppPrefs.SOUND_TYPE_CUSTOM_URI
            }
        }
    }

    fun refreshState() {
        isAutoAcceptEnabled = AppPrefs.isAutoAcceptEnabled(context)
        delayRange = roundDelaySec(AppPrefs.getMinDelaySec(context))..roundDelaySec(AppPrefs.getMaxDelaySec(context))
        autoLockAfterAction = AppPrefs.isAutoLockAfterAction(context)
        acceptAllTestMode = AppPrefs.isAcceptAllTestMode(context)
        filterMode = AppPrefs.getFilterMode(context)
        maxDistanceInput = formatDistance(AppPrefs.getMaxDistanceKm(context))
        addresses = AppPrefs.getAddresses(context)
        blacklist = AppPrefs.getBlacklist(context)
        accessibilityEnabled = isAccessibilityServiceEnabled(context)
        notificationEnabled = isNotificationListenerEnabled(context)
        fineLocationGranted = hasFineLocationPermission(context)
        backgroundLocationGranted = hasBackgroundLocationPermission(context)
        soundOnAccept = AppPrefs.isSoundOnAccept(context)
        soundType = AppPrefs.getSoundType(context)
        customSoundName = AppPrefs.getCustomSoundName(context)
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

    when (currentScreen) {
        Screen.WHITELIST -> {
            BackHandler { currentScreen = Screen.MAIN }
            AddressListScreen(
                modifier = modifier,
                title = "Белый список",
                inputLabel = "Адрес магазина",
                addButtonText = "Добавить",
                items = addresses.map { AddressListEntry(it.id, it.address, it.isEnabled) },
                onBack = { currentScreen = Screen.MAIN },
                onAdd = { text ->
                    addresses = AppPrefs.addAddress(context, text)
                },
                onToggle = { id, enabled ->
                    addresses = AppPrefs.updateAddressEnabled(context, id, enabled)
                },
                onEdit = { id, text ->
                    addresses = AppPrefs.updateAddressText(context, id, text)
                },
                onDelete = { id ->
                    addresses = AppPrefs.removeAddress(context, id)
                }
            )
        }

        Screen.BLACKLIST -> {
            BackHandler { currentScreen = Screen.MAIN }
            AddressListScreen(
                modifier = modifier,
                title = "Чёрный список",
                inputLabel = "Адрес для ЧС",
                addButtonText = "Добавить в ЧС",
                items = blacklist.map { AddressListEntry(it.id, it.text, it.isEnabled) },
                onBack = { currentScreen = Screen.MAIN },
                onAdd = { text ->
                    blacklist = AppPrefs.addBlacklistItem(context, text)
                },
                onToggle = { id, enabled ->
                    blacklist = AppPrefs.updateBlacklistItemEnabled(context, id, enabled)
                },
                onEdit = { id, text ->
                    blacklist = AppPrefs.updateBlacklistItemText(context, id, text)
                },
                onDelete = { id ->
                    blacklist = AppPrefs.removeBlacklistItem(context, id)
                }
            )
        }

        Screen.MAIN -> {
            MainSettingsScreen(
                modifier = modifier,
                isDarkTheme = isDarkTheme,
                onToggleTheme = onToggleTheme,
                isAutoAcceptEnabled = isAutoAcceptEnabled,
                onAutoAcceptEnabledChange = { checked ->
                    isAutoAcceptEnabled = checked
                    AppPrefs.setAutoAcceptEnabled(context, checked)
                            },
                delayRange = delayRange,
                onDelayRangeChange = { delayRange = it },
                onDelayRangeChangeFinished = {
                    AppPrefs.setDelayRange(context, delayRange.start, delayRange.endInclusive)
                    delayRange =
                        roundDelaySec(AppPrefs.getMinDelaySec(context))..roundDelaySec(AppPrefs.getMaxDelaySec(context))
                },
                autoLockAfterAction = autoLockAfterAction,
                onAutoLockAfterActionChange = { checked ->
                    autoLockAfterAction = checked
                    AppPrefs.setAutoLockAfterAction(context, checked)
                },
                acceptAllTestMode = acceptAllTestMode,
                onAcceptAllTestModeChange = { checked ->
                    acceptAllTestMode = checked
                    AppPrefs.setAcceptAllTestMode(context, checked)
                },
                soundOnAccept = soundOnAccept,
                onSoundOnAcceptChange = { checked ->
                    soundOnAccept = checked
                    AppPrefs.setSoundOnAccept(context, checked)
                },
                soundType = soundType,
                customSoundName = customSoundName,
                onSoundTypeSelect = { type ->
                    soundType = type
                    AppPrefs.setSoundType(context, type)
                },
                onPickCustomSound = {
                    val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_NOTIFICATION)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Выберите сигнал")
                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                        AppPrefs.getCustomSoundUri(context)?.let { uriString ->
                            runCatching { Uri.parse(uriString) }.getOrNull()?.let {
                                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, it)
                            }
                        }
                    }
                    ringtonePickerLauncher.launch(intent)
                },
                onTestSound = { SoundAlertHelper.playAcceptSound(context) },
                onStopSound = { SoundAlertHelper.stopSound() },
                filterMode = filterMode,
                onFilterModeChange = { mode ->
                    filterMode = mode
                    AppPrefs.setFilterMode(context, mode)
                },
                maxDistanceInput = maxDistanceInput,
                onMaxDistanceInputChange = { maxDistanceInput = sanitizeDecimalInput(it) },
                onSaveMaxDistance = {
                    val parsed = parseDistance(maxDistanceInput, AppPrefs.getMaxDistanceKm(context))
                    AppPrefs.setMaxDistanceKm(context, parsed)
                    maxDistanceInput = formatDistance(AppPrefs.getMaxDistanceKm(context))
                },

                addresses = addresses,
                blacklist = blacklist,
                accessibilityEnabled = accessibilityEnabled,
                notificationEnabled = notificationEnabled,
                fineLocationGranted = fineLocationGranted,
                backgroundLocationGranted = backgroundLocationGranted,
                permissionsExpanded = permissionsExpanded,
                onPermissionsExpandedChange = { permissionsExpanded = it },
                onOpenWhitelist = { currentScreen = Screen.WHITELIST },
                onOpenBlacklist = { currentScreen = Screen.BLACKLIST },
                onOpenAccessibilitySettings = {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                },
                onOpenNotificationSettings = {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                },
                onRequestLocationPermission = {
                    locationPermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        )
                    )
                },
                onRequestBackgroundLocationPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                    } else {
                        locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                            )
                        )
                    }
                }
            )
        }
    }
}

@Composable
private fun MainSettingsScreen(
    modifier: Modifier,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    isAutoAcceptEnabled: Boolean,
    onAutoAcceptEnabledChange: (Boolean) -> Unit,
    delayRange: ClosedFloatingPointRange<Float>,
    onDelayRangeChange: (ClosedFloatingPointRange<Float>) -> Unit,
    onDelayRangeChangeFinished: () -> Unit,
    autoLockAfterAction: Boolean,
    onAutoLockAfterActionChange: (Boolean) -> Unit,
    acceptAllTestMode: Boolean,
    onAcceptAllTestModeChange: (Boolean) -> Unit,
    soundOnAccept: Boolean,
    onSoundOnAcceptChange: (Boolean) -> Unit,
    soundType: String,
    customSoundName: String,
    onSoundTypeSelect: (String) -> Unit,
    onPickCustomSound: () -> Unit,
    onTestSound: () -> Unit,
    onStopSound: () -> Unit,
    filterMode: String,
    onFilterModeChange: (String) -> Unit,
    maxDistanceInput: String,
    onMaxDistanceInputChange: (String) -> Unit,
    onSaveMaxDistance: () -> Unit,

    addresses: List<StoreAddress>,
    blacklist: List<AddressItem>,
    accessibilityEnabled: Boolean,
    notificationEnabled: Boolean,
    fineLocationGranted: Boolean,
    backgroundLocationGranted: Boolean,
    permissionsExpanded: Boolean,
    onPermissionsExpandedChange: (Boolean) -> Unit,
    onOpenWhitelist: () -> Unit,
    onOpenBlacklist: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    onRequestBackgroundLocationPermission: () -> Unit,
) {
    val accentSwitchColors = SwitchDefaults.colors(
        checkedThumbColor = Color.White,
        checkedTrackColor = MaterialTheme.colorScheme.secondary,
        checkedBorderColor = MaterialTheme.colorScheme.secondary,
        uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
        uncheckedTrackColor = MaterialTheme.colorScheme.surface,
        uncheckedBorderColor = MaterialTheme.colorScheme.outline,
    )
    val accentCheckboxColors = CheckboxDefaults.colors(
        checkedColor = MaterialTheme.colorScheme.secondary,
        uncheckedColor = MaterialTheme.colorScheme.outline,
        checkmarkColor = MaterialTheme.colorScheme.onSecondary,
    )
    val accentRadioColors = RadioButtonDefaults.colors(
        selectedColor = MaterialTheme.colorScheme.secondary,
        unselectedColor = MaterialTheme.colorScheme.outline,
    )
    val accentSliderColors = SliderDefaults.colors(
        thumbColor = MaterialTheme.colorScheme.secondary,
        activeTrackColor = MaterialTheme.colorScheme.secondary,
        inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
        activeTickColor = MaterialTheme.colorScheme.onSecondary,
        inactiveTickColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val allPermissionsGranted = accessibilityEnabled &&
        notificationEnabled &&
        fineLocationGranted &&
        backgroundLocationGranted

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Дороу питух",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onToggleTheme) {
                    val iconColor = MaterialTheme.colorScheme.secondary
                    val cutoutColor = MaterialTheme.colorScheme.background
                    Canvas(modifier = Modifier.size(24.dp)) {
                        if (isDarkTheme) {
                            drawCircle(color = iconColor, radius = size.minDimension * 0.28f)
                            val rayCount = 8
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val innerR = size.minDimension * 0.40f
                            val outerR = size.minDimension * 0.50f
                            for (i in 0 until rayCount) {
                                val angle = ((kotlin.math.PI * 2.0 * i) / rayCount - kotlin.math.PI / 2.0).toFloat()
                                drawLine(
                                    color = iconColor,
                                    start = Offset(center.x + cos(angle) * innerR, center.y + sin(angle) * innerR),
                                    end = Offset(center.x + cos(angle) * outerR, center.y + sin(angle) * outerR),
                                    strokeWidth = size.minDimension * 0.08f,
                                    cap = StrokeCap.Round
                                )
                            }
                        } else {
                            drawCircle(color = iconColor, radius = size.minDimension * 0.42f)
                            drawCircle(
                                color = cutoutColor,
                                radius = size.minDimension * 0.36f,
                                center = Offset(size.width * 0.64f, size.height * 0.36f)
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
        ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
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
                        onCheckedChange = onAutoAcceptEnabledChange,
                        colors = accentSwitchColors
                    )
                }
            }
        }

        if (!allPermissionsGranted || permissionsExpanded) {
            item {
                Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
        ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Разрешения и статус",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            if (allPermissionsGranted) {
                                TextButton(onClick = { onPermissionsExpandedChange(false) }) {
                                    Text("Скрыть", color = MaterialTheme.colorScheme.secondary)
                                }
                            }
                        }
                        StatusRow(
                            title = "AccessibilityService",
                            enabled = accessibilityEnabled,
                            buttonText = "Настройки Accessibility",
                            onClick = onOpenAccessibilitySettings
                        )
                        StatusRow(
                            title = "Доступ к уведомлениям",
                            enabled = notificationEnabled,
                            buttonText = "Доступ к уведомлениям",
                            onClick = onOpenNotificationSettings
                        )
                        StatusRow(
                            title = "Геолокация (основная)",
                            enabled = fineLocationGranted,
                            buttonText = "Разрешить геолокацию",
                            onClick = onRequestLocationPermission
                        )
                        StatusRow(
                            title = "Геолокация в фоне",
                            enabled = backgroundLocationGranted,
                            buttonText = "Разрешить фоновую гео",
                            onClick = onRequestBackgroundLocationPermission
                        )
                    }
                }
            }
        }

        item {
            Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
        ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "Настройки", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Задержка клика: от ${formatDelay(delayRange.start)} до ${formatDelay(delayRange.endInclusive)} сек",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    RangeSlider(
                        value = delayRange,
                        onValueChange = { range ->
                            onDelayRangeChange(roundDelaySec(range.start)..roundDelaySec(range.endInclusive))
                        },
                        valueRange = 0.5f..10.0f,
                        onValueChangeFinished = onDelayRangeChangeFinished,
                        colors = accentSliderColors
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = autoLockAfterAction,
                            onCheckedChange = onAutoLockAfterActionChange,
                            colors = accentCheckboxColors
                        )
                        Text("Блокировать экран обратно после проверки")
                    }

                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "Звук при принятии заказа", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (soundOnAccept) "Включён" else "Выключен",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Switch(
                            checked = soundOnAccept,
                            onCheckedChange = onSoundOnAcceptChange,
                            colors = accentSwitchColors
                        )
                    }
                    if (soundOnAccept) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            SoundChoiceChip("По умолчанию", soundType == AppPrefs.SOUND_TYPE_DEFAULT_10S, Modifier.weight(1f)) {
                                onSoundTypeSelect(AppPrefs.SOUND_TYPE_DEFAULT_10S)
                            }
                            SoundChoiceChip("Своя мелодия", soundType == AppPrefs.SOUND_TYPE_CUSTOM_URI, Modifier.weight(1f)) {
                                onSoundTypeSelect(AppPrefs.SOUND_TYPE_CUSTOM_URI)
                            }
                        }
                        if (soundType == AppPrefs.SOUND_TYPE_CUSTOM_URI) {
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(onClick = onPickCustomSound, modifier = Modifier.fillMaxWidth()) {
                                Text("Мелодия: $customSoundName", maxLines = 1)
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = onStopSound, modifier = Modifier.weight(1f)) {
                                Text("Стоп")
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(onClick = onTestSound, modifier = Modifier.weight(1f)) {
                                Text("Проверить")
                            }
                        }
                    }

                    HorizontalDivider()
                    Text(text = "Режим фильтрации", style = MaterialTheme.typography.titleSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = filterMode == AppPrefs.FILTER_MODE_WHITELIST,
                            onClick = { onFilterModeChange(AppPrefs.FILTER_MODE_WHITELIST) },
                            colors = accentRadioColors
                        )
                        Text("По списку")
                        Spacer(modifier = Modifier.width(12.dp))
                        RadioButton(
                            selected = filterMode == AppPrefs.FILTER_MODE_DISTANCE,
                            onClick = { onFilterModeChange(AppPrefs.FILTER_MODE_DISTANCE) },
                            colors = accentRadioColors
                        )
                        Text("По расстоянию")
                    }

                    if (filterMode == AppPrefs.FILTER_MODE_DISTANCE) {
                        Text(text = "Макс. путь до магазина (км)")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = maxDistanceInput,
                                onValueChange = onMaxDistanceInputChange,
                                modifier = Modifier.width(120.dp),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    focusedBorderColor = MaterialTheme.colorScheme.secondary,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f),
                                    cursorColor = MaterialTheme.colorScheme.secondary,
                                )
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(onClick = onSaveMaxDistance) {
                                Text("Сохранить")
                            }
                        }
                    }
                }
            }
        }

        if (filterMode == AppPrefs.FILTER_MODE_DISTANCE) {
            item {
                ListEntryCard(
                    title = "Чёрный список",
                    subtitle = "Активно: ${blacklist.count { it.isEnabled }} из ${blacklist.size}",
                    onClick = onOpenBlacklist
                )
            }
        }

        if (filterMode == AppPrefs.FILTER_MODE_WHITELIST) {
            item {
                ListEntryCard(
                    title = "Белый список",
                    subtitle = "Активно: ${addresses.count { it.isEnabled }} из ${addresses.size}",
                    onClick = onOpenWhitelist
                )
            }
        }

        item {
            Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f))
        ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Тест",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Игнорируются все фильтры",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = acceptAllTestMode,
                        onCheckedChange = onAcceptAllTestModeChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onError,
                            checkedTrackColor = MaterialTheme.colorScheme.error,
                            checkedBorderColor = MaterialTheme.colorScheme.error,
                        )
                    )
                }
            }
        }

        item {
            if (allPermissionsGranted && !permissionsExpanded) {
                TextButton(
                    onClick = { onPermissionsExpandedChange(true) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Системные права (все активны)", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun SoundChoiceChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline
        ),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (selected) MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surface,
            contentColor = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
        )
    ) {
        Text(label, maxLines = 1)
    }
}

@Composable
private fun ListEntryCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall)
            }
            Text(
                text = ">",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddressListScreen(
    modifier: Modifier,
    title: String,
    inputLabel: String,
    addButtonText: String,
    items: List<AddressListEntry>,
    onBack: () -> Unit,
    onAdd: (String) -> Unit,
    onToggle: (Long, Boolean) -> Unit,
    onEdit: (Long, String) -> Unit,
    onDelete: (Long) -> Unit,
) {
    var newAddress by remember { mutableStateOf("") }
    var editingItem by remember { mutableStateOf<AddressListEntry?>(null) }
    var editingText by remember { mutableStateOf("") }

    if (editingItem != null) {
        AlertDialog(
            onDismissRequest = { editingItem = null },
            title = { Text("Редактировать адрес") },
            text = {
                OutlinedTextField(
                    value = editingText,
                    onValueChange = { editingText = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Адрес") },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedBorderColor = MaterialTheme.colorScheme.secondary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f),
                        focusedLabelColor = MaterialTheme.colorScheme.secondary,
                        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        cursorColor = MaterialTheme.colorScheme.secondary,
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val item = editingItem ?: return@TextButton
                    val trimmed = editingText.trim()
                    if (trimmed.isNotEmpty()) {
                        onEdit(item.id, trimmed)
                        editingItem = null
                    }
                }) {
                    Text("Сохранить")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingItem = null }) {
                    Text("Отмена")
                }
            }
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(title) },
            navigationIcon = {
                TextButton(onClick = onBack) {
                    Text("< Назад", color = Color.White)
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
                titleContentColor = Color.White,
                navigationIconContentColor = Color.White,
            )
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

        item {
            Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
        ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newAddress,
                            onValueChange = { newAddress = it },
                            modifier = Modifier.weight(1f),
                            label = { Text(inputLabel) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                focusedBorderColor = MaterialTheme.colorScheme.secondary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f),
                                focusedLabelColor = MaterialTheme.colorScheme.secondary,
                                unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                cursorColor = MaterialTheme.colorScheme.secondary,
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = {
                            val trimmed = newAddress.trim()
                            if (trimmed.isNotEmpty()) {
                                onAdd(trimmed)
                                newAddress = ""
                            }
                        }) {
                            Text(addButtonText)
                        }
                    }
                }
            }
        }

        if (items.isEmpty()) {
            item {
                Text(
                    text = "Список пуст",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(items, key = { it.id }) { item ->
            Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
        ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = item.isEnabled,
                        onCheckedChange = { checked -> onToggle(item.id, checked) },
                        colors = CheckboxDefaults.colors(
                            checkedColor = MaterialTheme.colorScheme.secondary,
                            uncheckedColor = MaterialTheme.colorScheme.outline,
                            checkmarkColor = MaterialTheme.colorScheme.onSecondary,
                        )
                    )
                    Text(
                        text = item.text,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    )
                    IconButton(onClick = {
                        editingItem = item
                        editingText = item.text
                    }) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Редактировать"
                        )
                    }
                    IconButton(onClick = { onDelete(item.id) }) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Удалить",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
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
        OutlinedButton(
            onClick = onClick,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.secondary)
        ) {
            Text(buttonText)
        }
    }
}

private fun roundDelaySec(value: Float): Float {
    return (value * 100f).roundToInt() / 100f
}

private fun formatDelay(value: Float): String {
    return String.format(Locale.US, "%.2f", value)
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

private fun parseDistance(value: String, fallback: Float): Float {
    return (value.toFloatOrNull() ?: fallback).coerceIn(0.1f, 100f)
}

private fun formatDistance(value: Float): String {
    return String.format(java.util.Locale.US, "%.1f", value)
}

private fun hasFineLocationPermission(context: Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    return fine || coarse
}

private fun hasBackgroundLocationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    } else {
        hasFineLocationPermission(context)
    }
}

private fun isAccessibilityServiceEnabled(context: Context): Boolean {
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ).orEmpty()
    if (enabledServices.isBlank()) {
        return false
    }
    val expected = ComponentName(context, OrderAccessibilityService::class.java).flattenToString()
    return TextUtils.SimpleStringSplitter(':').apply { setString(enabledServices) }
        .any { it.equals(expected, ignoreCase = true) || it.contains(context.packageName) }
}

private fun isNotificationListenerEnabled(context: Context): Boolean {
    val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(context)
    return enabledPackages.contains(context.packageName)
}
