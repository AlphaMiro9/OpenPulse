package com.maxrave.simpmusic.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MenuDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.kyant.backdrop.backdrops.rememberBackdrop as rememberDrawnBackdrop
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.maxrave.simpmusic.Platform
import com.maxrave.simpmusic.expect.ui.LocalAppBackdrop
import com.maxrave.simpmusic.expect.ui.PlatformBackdrop
import com.maxrave.simpmusic.getPlatform
import com.maxrave.simpmusic.ui.theme.LocalIsDarkTheme
import com.maxrave.simpmusic.ui.theme.LocalLiquidGlassEnabled

private val DialogShape = RoundedCornerShape(28.dp)
private val MenuShape = RoundedCornerShape(20.dp)

// What a dialog draws over the page behind it. The glass samples the page with it, like SheetSurface.
private val DialogScrim = Color.Black.copy(alpha = 0.5f)

// A menu does not dim the page, so over a bright picture light text needs this much more dark under it.
private val MenuScrim = Color.Black.copy(alpha = 0.45f)

/**
 * The recorded page for glass in a window of its own, or null to draw that window flat. Android puts
 * every dialog and menu in a window that knows nothing of where the page lies under it, so the glass
 * would show the wrong part of the page there.
 */
@Composable
private fun windowBackdrop(page: PlatformBackdrop?): PlatformBackdrop? =
    page?.takeIf { LocalLiquidGlassEnabled.current && getPlatform() == Platform.Desktop }

/** The thick glass of a panel with text on it: more blur and a denser veil than a button's. */
@Composable
private fun Modifier.glassPanel(
    backdrop: PlatformBackdrop,
    shape: Shape,
    scrim: Color,
): Modifier {
    val isDark = LocalIsDarkTheme.current
    val dimmed =
        rememberDrawnBackdrop(backdrop) { drawPage ->
            drawPage()
            drawRect(scrim)
        }
    return drawInteractiveGlass(
        isDark = isDark,
        backdrop = dimmed,
        layer = null,
        luminance = { 0.5f },
        shape = shape,
        interaction = null,
        highlight = Highlight(width = 1.dp),
        blurScale = 3f,
        minScrim = if (isDark) 0.4f else 0.7f,
        maxScrim = if (isDark) 0.55f else 0.8f,
        lensHeight = 12.dp,
        lensAmount = 24.dp,
        innerShadow =
            InnerShadow(
                radius = 12.dp,
                offset = DpOffset.Zero,
                color = Color.Black.copy(alpha = if (isDark) 0.35f else 0.12f),
            ),
    )
}

/** [GlassDropdownMenu]'s look for a panel drawn in the app's own window, over the page [backdrop] records. */
@Composable
fun Modifier.glassMenu(
    backdrop: PlatformBackdrop,
    shape: Shape = MenuShape,
): Modifier =
    if (LocalLiquidGlassEnabled.current) {
        glassPanel(backdrop, shape, if (LocalIsDarkTheme.current) MenuScrim else Color.Transparent)
    } else {
        background(MenuDefaults.containerColor, shape)
    }

/** Material's alert dialog on glass. With glass off it is the plain one. */
@Composable
fun GlassAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    containerColor: Color = AlertDialogDefaults.containerColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    properties: DialogProperties = DialogProperties(),
    // App's own dialogs are composed outside the screens that provide it, so they pass it in.
    page: PlatformBackdrop? = LocalAppBackdrop.current,
) {
    val backdrop = windowBackdrop(page)
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = if (backdrop != null) modifier.glassPanel(backdrop, DialogShape, DialogScrim) else modifier,
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        shape = DialogShape,
        containerColor = if (backdrop != null) Color.Transparent else containerColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        tonalElevation = if (backdrop != null) 0.dp else AlertDialogDefaults.TonalElevation,
        properties = properties,
    )
}

/** Material's drop-down menu on glass. With glass off it is the plain one. */
@Composable
fun GlassDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = MenuShape,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val backdrop = windowBackdrop(LocalAppBackdrop.current)
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = if (backdrop != null) modifier.glassPanel(backdrop, shape, if (LocalIsDarkTheme.current) MenuScrim else Color.Transparent) else modifier,
        shape = shape,
        containerColor = if (backdrop != null) Color.Transparent else MenuDefaults.containerColor,
        tonalElevation = if (backdrop != null) 0.dp else MenuDefaults.TonalElevation,
        shadowElevation = if (backdrop != null) 0.dp else MenuDefaults.ShadowElevation,
        border = border,
        content = content,
    )
}
