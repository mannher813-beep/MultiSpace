package com.techsen.multispace

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.techsen.multispace.floating.FloatingDockService
import kotlin.math.roundToInt

private val Navy = Color(0xFF101827)
private val Panel = Color(0xFF1B2738)
private val PanelElevated = Color(0xFF24344B)
private val Blue = Color(0xFF3978F6)
private val BlueSoft = Color(0xFF8EB1FF)
private val Green = Color(0xFF34D399)
private val Amber = Color(0xFFFBBF24)
private val Danger = Color(0xFFEF4444)
private val TextMuted = Color(0xFF9EACC1)

private enum class AppFilter { ALL, FAVORITES, RECENT }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        MultiSpacePrefs.init(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 20)
        }

        setContent {
            MultiSpaceTheme {
                MultiSpaceHome()
            }
        }
    }
}

@Composable
private fun MultiSpaceTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Blue,
            secondary = BlueSoft,
            background = Navy,
            surface = Panel,
            surfaceVariant = PanelElevated,
            onPrimary = Color.White,
            onBackground = Color.White,
            onSurface = Color.White,
            onSurfaceVariant = TextMuted
        ),
        content = content
    )
}

@Composable
private fun MultiSpaceHome() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val settings by MultiSpacePrefs.settings.collectAsState()
    val dockRunning by FloatingDockService.isRunning.collectAsState()

    var apps by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var isLoadingApps by remember { mutableStateOf(true) }
    var refreshTrigger by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(AppFilter.ALL) }
    var showSettings by remember { mutableStateOf(false) }

    var overlayGranted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var batteryUnrestricted by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }

    // Refresh permissions, battery state, and app list whenever returning to the app.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                overlayGranted = Settings.canDrawOverlays(context)
                batteryUnrestricted = isIgnoringBatteryOptimizations(context)
                refreshTrigger++
                if (FloatingDockService.isRunning.value) {
                    val refreshIntent = Intent(context, FloatingDockService::class.java).apply {
                        action = FloatingDockService.ACTION_REFRESH
                    }
                    try {
                        context.startService(refreshIntent)
                    } catch (_: Exception) {
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(refreshTrigger) {
        val loaded = loadLaunchableApps(context)
        apps = loaded
        isLoadingApps = false
    }

    val appsByPackage = remember(apps) { apps.associateBy { it.packageName } }
    val pinnedSet = remember(settings.pinnedPackages) { settings.pinnedPackages.toSet() }
    val pinnedApps = remember(settings.pinnedPackages, appsByPackage) {
        settings.pinnedPackages.mapNotNull { appsByPackage[it] }
    }
    val recentApps = remember(settings.recentPackages, appsByPackage) {
        settings.recentPackages.mapNotNull { appsByPackage[it] }
    }

    val filteredApps = remember(apps, pinnedApps, recentApps, filter, query) {
        val base = when (filter) {
            AppFilter.ALL -> apps
            AppFilter.FAVORITES -> pinnedApps
            AppFilter.RECENT -> recentApps
        }
        if (query.isBlank()) {
            base
        } else {
            val trimmed = query.trim()
            base.filter {
                it.label.contains(trimmed, ignoreCase = true) ||
                    it.packageName.contains(trimmed, ignoreCase = true)
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Navy) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(Blue),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_multispace_mono),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = stringResource(R.string.app_tagline),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                    StatusPill(active = dockRunning)
                }
            }

            // Dock control card
            item(key = "control_card") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Panel),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(R.string.section_workspace),
                            color = BlueSoft,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.dock_description),
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(14.dp))

                        Button(
                            onClick = {
                                overlayGranted = Settings.canDrawOverlays(context)
                                if (!overlayGranted) {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.error_overlay_required),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    val intent = Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                    try {
                                        context.startActivity(intent)
                                    } catch (_: Exception) {
                                    }
                                } else if (dockRunning) {
                                    context.stopService(Intent(context, FloatingDockService::class.java))
                                } else {
                                    ContextCompat.startForegroundService(
                                        context,
                                        Intent(context, FloatingDockService::class.java)
                                    )
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (dockRunning && overlayGranted) Danger else Blue
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text(
                                text = when {
                                    !overlayGranted -> stringResource(R.string.action_grant_overlay)
                                    dockRunning -> stringResource(R.string.action_disable_dock)
                                    else -> stringResource(R.string.action_enable_dock)
                                },
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (overlayGranted) Green else Amber)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    if (overlayGranted) R.string.overlay_granted else R.string.overlay_missing
                                ),
                                color = TextMuted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }

                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (batteryUnrestricted) Green else Amber)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    if (batteryUnrestricted) R.string.battery_unrestricted
                                    else R.string.battery_restricted
                                ),
                                color = TextMuted,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (!batteryUnrestricted) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = { openBatteryOptimizationSettings(context) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_battery),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.action_battery_settings))
                            }
                        }
                    }
                }
            }

            // Collapsible dock settings card
            item(key = "settings_card") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Panel),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showSettings = !showSettings }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.section_settings),
                                color = BlueSoft,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                painter = painterResource(
                                    if (showSettings) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down
                                ),
                                contentDescription = null,
                                tint = TextMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        AnimatedVisibility(visible = showSettings) {
                            Column(
                                modifier = Modifier.padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    bottom = 14.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.setting_start_collapsed),
                                        color = Color.White,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Switch(
                                        checked = settings.startCollapsed,
                                        onCheckedChange = {
                                            MultiSpacePrefs.setStartCollapsed(context, it)
                                        },
                                        colors = SwitchDefaults.colors(checkedTrackColor = Blue)
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.setting_adjacent_launch),
                                            color = Color.White,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Text(
                                            text = stringResource(R.string.setting_adjacent_hint),
                                            color = TextMuted,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Switch(
                                        checked = settings.adjacentLaunch,
                                        onCheckedChange = {
                                            MultiSpacePrefs.setAdjacentLaunch(context, it)
                                        },
                                        colors = SwitchDefaults.colors(checkedTrackColor = Blue)
                                    )
                                }

                                Column {
                                    Text(
                                        text = stringResource(
                                            R.string.setting_opacity,
                                            (settings.dockOpacity * 100f).roundToInt()
                                        ),
                                        color = Color.White,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Slider(
                                        value = settings.dockOpacity,
                                        onValueChange = {
                                            MultiSpacePrefs.setDockOpacity(context, it)
                                        },
                                        valueRange = MultiSpacePrefs.MIN_OPACITY..MultiSpacePrefs.MAX_OPACITY,
                                        colors = SliderDefaults.colors(
                                            thumbColor = Blue,
                                            activeTrackColor = Blue
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Pinned favorites quick strip
            if (pinnedApps.isNotEmpty()) {
                item(key = "favorites_strip") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.section_favorites),
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(pinnedApps, key = { "fav_${it.packageName}" }) { app ->
                                FavoriteChipCard(
                                    app = app,
                                    onClick = {
                                        launchApp(context, app.packageName, app.label)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Catalog header, filters & search
            item(key = "catalog_controls") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.section_apps),
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (filteredApps.size == 1) {
                                stringResource(R.string.apps_count_single)
                            } else {
                                stringResource(R.string.apps_count_plural, filteredApps.size)
                            },
                            color = TextMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppFilterChip(
                            label = "${stringResource(R.string.filter_all)} (${apps.size})",
                            selected = filter == AppFilter.ALL,
                            onClick = { filter = AppFilter.ALL }
                        )
                        AppFilterChip(
                            label = "${stringResource(R.string.filter_favorites)} (${pinnedApps.size})",
                            selected = filter == AppFilter.FAVORITES,
                            onClick = { filter = AppFilter.FAVORITES }
                        )
                        AppFilterChip(
                            label = "${stringResource(R.string.filter_recent)} (${recentApps.size})",
                            selected = filter == AppFilter.RECENT,
                            onClick = { filter = AppFilter.RECENT }
                        )
                    }

                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        placeholder = {
                            Text(stringResource(R.string.search_placeholder), color = TextMuted)
                        },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_search),
                                contentDescription = null,
                                tint = TextMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        trailingIcon = if (query.isNotEmpty()) {
                            {
                                IconButton(onClick = { query = "" }) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_close),
                                        contentDescription = stringResource(R.string.action_clear_search),
                                        tint = TextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Blue,
                            unfocusedBorderColor = PanelElevated,
                            focusedContainerColor = Panel,
                            unfocusedContainerColor = Panel,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )
                }
            }

            // App list states
            if (isLoadingApps) {
                item(key = "loading") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(color = Blue, modifier = Modifier.size(28.dp))
                        Text(
                            text = stringResource(R.string.apps_loading),
                            color = TextMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            } else if (filteredApps.isEmpty()) {
                item(key = "empty") {
                    val emptyRes = when {
                        query.isNotBlank() -> R.string.empty_search
                        filter == AppFilter.FAVORITES -> R.string.empty_favorites
                        filter == AppFilter.RECENT -> R.string.empty_recent
                        else -> R.string.empty_search
                    }
                    Text(
                        text = stringResource(emptyRes),
                        color = TextMuted,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp, horizontal = 16.dp)
                    )
                }
            } else {
                itemsIndexed(
                    items = filteredApps,
                    key = { _, app -> "${filter.name}_${app.packageName}" }
                ) { index, app ->
                    val isPinned = app.packageName in pinnedSet
                    val canReorder = filter == AppFilter.FAVORITES && query.isBlank()
                    AppRow(
                        app = app,
                        isPinned = isPinned,
                        showPackage = query.isNotBlank(),
                        canMoveUp = canReorder && index > 0,
                        canMoveDown = canReorder && index < filteredApps.lastIndex,
                        onLaunch = { launchApp(context, app.packageName, app.label) },
                        onTogglePin = { MultiSpacePrefs.togglePinned(context, app.packageName) },
                        onMoveUp = { MultiSpacePrefs.movePinned(context, app.packageName, -1) },
                        onMoveDown = { MultiSpacePrefs.movePinned(context, app.packageName, 1) }
                    )
                }
            }

            item(key = "bottom_spacer") {
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun StatusPill(active: Boolean) {
    val dotColor = if (active) Green else TextMuted
    val bgColor = if (active) Green.copy(alpha = 0.14f) else PanelElevated
    val textColor = if (active) Green else TextMuted
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bgColor)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(if (active) R.string.dock_status_active else R.string.dock_status_inactive),
            color = textColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun AppFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = Blue.copy(alpha = 0.22f),
            selectedLabelColor = BlueSoft,
            containerColor = Panel,
            labelColor = TextMuted
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = PanelElevated,
            selectedBorderColor = Blue
        )
    )
}

@Composable
private fun FavoriteChipCard(app: AppInfo, onClick: () -> Unit) {
    val imageBitmap = remember(app.icon) { app.icon.asImageBitmap() }
    Column(
        modifier = Modifier
            .width(72.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Panel)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            bitmap = imageBitmap,
            contentDescription = stringResource(R.string.cd_app_icon, app.label),
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = app.label,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun AppRow(
    app: AppInfo,
    isPinned: Boolean,
    showPackage: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onLaunch: () -> Unit,
    onTogglePin: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    val imageBitmap = remember(app.icon) { app.icon.asImageBitmap() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Panel)
            .clickable(onClick = onLaunch)
            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            bitmap = imageBitmap,
            contentDescription = stringResource(R.string.cd_app_icon, app.label),
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = app.label,
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (showPackage) {
                Text(
                    text = app.packageName,
                    color = TextMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (canMoveUp) {
            IconButton(onClick = onMoveUp, modifier = Modifier.size(34.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_up),
                    contentDescription = stringResource(R.string.action_move_up),
                    tint = TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        if (canMoveDown) {
            IconButton(onClick = onMoveDown, modifier = Modifier.size(34.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_down),
                    contentDescription = stringResource(R.string.action_move_down),
                    tint = TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        IconButton(onClick = onTogglePin, modifier = Modifier.size(38.dp)) {
            Icon(
                painter = painterResource(
                    if (isPinned) R.drawable.ic_star_filled else R.drawable.ic_star_outline
                ),
                contentDescription = stringResource(
                    if (isPinned) R.string.action_unpin_favorite else R.string.action_pin_favorite
                ),
                tint = Color.Unspecified,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
