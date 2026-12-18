package com.kevinrempel.worktime

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes

/**
 * Selectable launcher icons. Each one is an <activity-alias> in the manifest pointing at MainActivity;
 * exactly one alias is enabled, and that one decides the icon on the home screen.
 */
enum class AppIcon(val alias: String, @StringRes val label: Int, @ColorRes val background: Int, @DrawableRes val foreground: Int) {
    RING("IconRing", R.string.icon_ring, R.color.ic_launcher_background, R.drawable.ic_launcher_foreground),
    CLOCK("IconClock", R.string.icon_clock, R.color.ic_launcher_clock_background, R.drawable.ic_launcher_clock_foreground),
    PLACES("IconPlaces", R.string.icon_places, R.color.ic_launcher_places_background, R.drawable.ic_launcher_places_foreground),
    TAG("IconTag", R.string.icon_tag, R.color.ic_launcher_tag_background, R.drawable.ic_launcher_tag_foreground),
    SLICE("IconSlice", R.string.icon_slice, R.color.ic_launcher_slice_background, R.drawable.ic_launcher_slice_foreground),
    TAP("IconTap", R.string.icon_tap, R.color.ic_launcher_tap_background, R.drawable.ic_launcher_tap_foreground);

    fun component(context: Context) = ComponentName(context.packageName, "com.kevinrempel.worktime.$alias")
}

object AppIcons {
    fun current(context: Context): AppIcon {
        val pm = context.packageManager
        return AppIcon.entries.firstOrNull { icon ->
            when (pm.getComponentEnabledSetting(icon.component(context))) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == AppIcon.RING // manifest default
                else -> false
            }
        } ?: AppIcon.RING
    }

    fun set(context: Context, chosen: AppIcon) {
        val pm = context.packageManager
        // Enable the new one first so there is never a moment without a launcher entry.
        pm.setComponentEnabledSetting(chosen.component(context), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        AppIcon.entries.filter { it != chosen }.forEach {
            pm.setComponentEnabledSetting(it.component(context), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
    }
}
