package com.maxrave.simpmusic.expect

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import com.maxrave.media3.di.stopService
import org.koin.mp.KoinPlatform.getKoin

// One <activity-alias> per icon in androidApp's manifest. The class names are fixed forever: renaming one
// strands every install that has it enabled.
private fun AppIconStyle.aliasName(): String =
    when (this) {
        AppIconStyle.LIQUID_GLASS -> "com.maxrave.simpmusic.AppIconLiquidGlass"
        AppIconStyle.OLD_SCHOOL -> "com.maxrave.simpmusic.AppIconOldSchool"
        AppIconStyle.MINIMALISM_LIGHT -> "com.maxrave.simpmusic.AppIconMinimalismLight"
        AppIconStyle.MINIMALISM_DARK -> "com.maxrave.simpmusic.AppIconMinimalismDark"
        AppIconStyle.PIXEL -> "com.maxrave.simpmusic.AppIconPixel"
        AppIconStyle.GLASS -> "com.maxrave.simpmusic.AppIconGlass"
        AppIconStyle.GLASS_DARK -> "com.maxrave.simpmusic.AppIconGlassDark"
    }

/** The glass icons with a rounded square plate, for launchers that leave an icon its corners. */
private fun AppIconStyle.squareAliasName(): String? =
    when (this) {
        AppIconStyle.GLASS -> "com.maxrave.simpmusic.AppIconGlassSquare"
        AppIconStyle.GLASS_DARK -> "com.maxrave.simpmusic.AppIconGlassDarkSquare"
        else -> null
    }

private fun AppIconStyle.aliasNames(): List<String> = listOfNotNull(aliasName(), squareAliasName())

/** Whether the system's icon shape reaches far enough into all four corners to show a square plate's rim there. */
private fun keepsIconCorners(mask: Path): Boolean {
    val bounds = RectF().also { mask.computeBounds(it, true) }
    if (bounds.isEmpty) return false
    // Scaled up, since a Region only knows whole pixels.
    val scaled = Path(mask).apply { transform(Matrix().apply { setRectToRect(bounds, RectF(0f, 0f, 1000f, 1000f), Matrix.ScaleToFit.FILL) }) }
    val region = Region().apply { setPath(scaled, Region(0, 0, 1000, 1000)) }
    // On the diagonal a circle ends at 146, the usual squircle at 100 and the plate itself at 79.
    return listOf(120, 880).all { x -> listOf(120, 880).all { y -> region.contains(x, y) } }
}

private fun systemIconMask(): Path =
    AdaptiveIconDrawable(ColorDrawable(Color.BLACK), null).apply { setBounds(0, 0, 1000, 1000) }.iconMask

actual fun currentAppIcon(): AppIconStyle? {
    val context: Context = getKoin().get()
    val packageManager = context.packageManager
    // An alias never switched is in its manifest state: only LIQUID_GLASS is enabled there.
    return AppIconStyle.entries.firstOrNull { style ->
        style.aliasNames().any {
            packageManager.getComponentEnabledSetting(ComponentName(context, it)) ==
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }
    } ?: AppIconStyle.LIQUID_GLASS
}

actual fun setAppIcon(style: AppIconStyle) {
    val context: Context = getKoin().get()
    val packageManager = context.packageManager
    val alias = style.squareAliasName()?.takeIf { keepsIconCorners(systemIconMask()) } ?: style.aliasName()
    // Enable the new one first, so the app is never left with no launcher entry.
    packageManager.setComponentEnabledSetting(
        ComponentName(context, alias),
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
        PackageManager.DONT_KILL_APP,
    )
    AppIconStyle.entries.flatMap { it.aliasNames() }.filter { it != alias }.forEach {
        packageManager.setComponentEnabledSetting(
            ComponentName(context, it),
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }
    // DONT_KILL_APP keeps the process alive until every alias is switched; closing it is the user's
    // confirmed choice, done the way a backup restore does it (stop playback, then exit).
    stopService(context)
    Runtime.getRuntime().exit(0)
}
