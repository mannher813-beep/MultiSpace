package com.techsen.multispace

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DockSettings(
    val pinnedPackages: List<String> = emptyList(),
    val recentPackages: List<String> = emptyList(),
    val dockYFraction: Float = 0.25f,
    val dockOnRight: Boolean = true,
    val dockOpacity: Float = 0.94f,
    val startCollapsed: Boolean = false,
    val adjacentLaunch: Boolean = false
)

object MultiSpacePrefs {
    private const val PREFS_NAME = "multispace_prefs"
    private const val KEY_PINNED = "pinned_packages"
    private const val KEY_RECENT = "recent_packages"
    private const val KEY_DOCK_Y_FRACTION = "dock_y_fraction"
    private const val KEY_DOCK_ON_RIGHT = "dock_on_right"
    private const val KEY_DOCK_OPACITY = "dock_opacity"
    private const val KEY_START_COLLAPSED = "start_collapsed"
    private const val KEY_ADJACENT_LAUNCH = "adjacent_launch"
    private const val SEP = "|"
    private const val MAX_PINNED = 16
    private const val MAX_RECENT = 10

    const val MIN_OPACITY = 0.65f
    const val MAX_OPACITY = 1.0f

    private var initialized = false
    private lateinit var prefs: SharedPreferences

    private val _settings = MutableStateFlow(DockSettings())
    val settings: StateFlow<DockSettings> = _settings.asStateFlow()

    fun init(context: Context): SharedPreferences {
        if (!initialized) {
            synchronized(this) {
                if (!initialized) {
                    prefs = context.applicationContext
                        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    _settings.value = readSettings()
                    initialized = true
                }
            }
        }
        return prefs
    }

    fun current(context: Context): DockSettings {
        init(context)
        return _settings.value
    }

    private fun readSettings(): DockSettings {
        val pinned = decodeList(prefs.getString(KEY_PINNED, null))
        val recent = decodeList(prefs.getString(KEY_RECENT, null))
        return DockSettings(
            pinnedPackages = pinned,
            recentPackages = recent,
            dockYFraction = prefs.getFloat(KEY_DOCK_Y_FRACTION, 0.25f).coerceIn(0.05f, 0.88f),
            dockOnRight = prefs.getBoolean(KEY_DOCK_ON_RIGHT, true),
            dockOpacity = prefs.getFloat(KEY_DOCK_OPACITY, 0.94f).coerceIn(MIN_OPACITY, MAX_OPACITY),
            startCollapsed = prefs.getBoolean(KEY_START_COLLAPSED, false),
            adjacentLaunch = prefs.getBoolean(KEY_ADJACENT_LAUNCH, false)
        )
    }

    fun togglePinned(context: Context, packageName: String): Boolean {
        init(context)
        val currentList = _settings.value.pinnedPackages.toMutableList()
        val nowPinned = if (currentList.contains(packageName)) {
            currentList.remove(packageName)
            false
        } else {
            if (currentList.size >= MAX_PINNED) {
                currentList.removeAt(currentList.lastIndex)
            }
            currentList.add(packageName)
            true
        }
        prefs.edit().putString(KEY_PINNED, encodeList(currentList)).apply()
        _settings.value = _settings.value.copy(pinnedPackages = currentList)
        return nowPinned
    }

    fun movePinned(context: Context, packageName: String, delta: Int) {
        init(context)
        val list = _settings.value.pinnedPackages.toMutableList()
        val idx = list.indexOf(packageName)
        if (idx == -1) return
        val newIdx = (idx + delta).coerceIn(0, list.lastIndex)
        if (newIdx == idx) return
        val item = list.removeAt(idx)
        list.add(newIdx, item)
        prefs.edit().putString(KEY_PINNED, encodeList(list)).apply()
        _settings.value = _settings.value.copy(pinnedPackages = list)
    }

    fun recordRecent(context: Context, packageName: String) {
        if (packageName == context.packageName) return
        init(context)
        val list = _settings.value.recentPackages.toMutableList()
        list.remove(packageName)
        list.add(0, packageName)
        val trimmed = list.take(MAX_RECENT)
        prefs.edit().putString(KEY_RECENT, encodeList(trimmed)).apply()
        _settings.value = _settings.value.copy(recentPackages = trimmed)
    }

    fun saveDockPosition(context: Context, yFraction: Float, onRight: Boolean) {
        init(context)
        val clampedY = yFraction.coerceIn(0.05f, 0.88f)
        prefs.edit()
            .putFloat(KEY_DOCK_Y_FRACTION, clampedY)
            .putBoolean(KEY_DOCK_ON_RIGHT, onRight)
            .apply()
        _settings.value = _settings.value.copy(dockYFraction = clampedY, dockOnRight = onRight)
    }

    fun setDockOpacity(context: Context, opacity: Float) {
        init(context)
        val clamped = opacity.coerceIn(MIN_OPACITY, MAX_OPACITY)
        prefs.edit().putFloat(KEY_DOCK_OPACITY, clamped).apply()
        _settings.value = _settings.value.copy(dockOpacity = clamped)
    }

    fun setStartCollapsed(context: Context, collapsed: Boolean) {
        init(context)
        prefs.edit().putBoolean(KEY_START_COLLAPSED, collapsed).apply()
        _settings.value = _settings.value.copy(startCollapsed = collapsed)
    }

    fun setAdjacentLaunch(context: Context, enabled: Boolean) {
        init(context)
        prefs.edit().putBoolean(KEY_ADJACENT_LAUNCH, enabled).apply()
        _settings.value = _settings.value.copy(adjacentLaunch = enabled)
    }

    private fun encodeList(items: List<String>): String =
        items.filter { it.isNotBlank() }.distinct().joinToString(SEP)

    private fun decodeList(raw: String?): List<String> =
        raw?.split(SEP)?.filter { it.isNotBlank() }?.distinct().orEmpty()
}
