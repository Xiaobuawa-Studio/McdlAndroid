package hk.xbu.mcdl

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ui.feice.mochi.basic.*
import ui.feice.mochi.effect.glass.LocalMochiBackdrop
import ui.feice.mochi.effect.glass.MochiGlassSurface
import ui.feice.mochi.ios.MochiIosTheme
import ui.feice.mochi.theme.MochiGlass
import ui.feice.mochi.theme.MochiGlassStyle
import ui.feice.mochi.theme.MochiTheme

internal val LocalDockSpace = staticCompositionLocalOf { 0.dp }
internal val MonetAvailable get() = android.os.Build.VERSION.SDK_INT >= 31

internal enum class MonetPalette(val label: String, val style: ui.feice.mochi.theme.PaletteStyle?) {
    System("系统配色", null),
    Tonal("柔和同色", ui.feice.mochi.theme.PaletteStyle.TonalSpot),
    Expressive("对比撞色", ui.feice.mochi.theme.PaletteStyle.Expressive),
    Vibrant("鲜明高饱和", ui.feice.mochi.theme.PaletteStyle.Vibrant),
    Neutral("低饱和灰调", ui.feice.mochi.theme.PaletteStyle.Neutral);

    companion object {
        fun fromPreference(value: String?): MonetPalette = entries.firstOrNull { it.name == value } ?: System
    }
}

@Composable
internal fun wallpaperColors(dark: Boolean, palette: MonetPalette): ui.feice.mochi.theme.MochiColorScheme {
    val style = palette.style ?: return ui.feice.mochi.theme.dynamicMochiColorScheme(dark = dark, pureBlackDark = false)
    val controller = remember(style) {
        ui.feice.mochi.theme.ThemeController(colorSchemeMode = ui.feice.mochi.theme.ColorSchemeMode.MonetSystem,
            paletteStyle = style, pureBlackDark = false)
    }
    return controller.colorScheme(dark, pureBlackDark = false)
}

internal fun withWallpaperAccents(ios: ui.feice.mochi.theme.MochiColorScheme, system: ui.feice.mochi.theme.MochiColorScheme) =
    ios.copy(primary = system.primary, onPrimary = system.onPrimary,
        inversePrimary = system.inversePrimary, surfaceTint = system.primary,
        primaryContainer = system.primaryContainer, onPrimaryContainer = system.onPrimaryContainer,
        secondary = system.secondary, onSecondary = system.onSecondary,
        secondaryContainer = system.secondaryContainer, onSecondaryContainer = system.onSecondaryContainer,
        tertiary = system.tertiary, onTertiary = system.onTertiary,
        tertiaryContainer = system.tertiaryContainer, onTertiaryContainer = system.onTertiaryContainer)
internal val Frosted = MochiGlass(style = MochiGlassStyle.Frosted, adaptive = false)
internal val GlassPanelShape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
internal val GlassPillShape = androidx.compose.foundation.shape.CircleShape

internal object GlassTheme {
    val colorScheme @Composable get() = MochiTheme.colorScheme
    val typography get() = GlassType
}

internal object GlassType {
    val headlineSmall = TextStyle(fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
    val titleLarge = TextStyle(fontSize = 21.sp, lineHeight = 29.sp, fontWeight = FontWeight.SemiBold)
    val titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
    val bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 19.sp)
    val labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
    val labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium)
    val labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp)
}

@Composable
internal fun McdlGlassTheme(dark: Boolean, monet: Boolean, palette: MonetPalette, content: @Composable () -> Unit) {
    MochiIosTheme(isDark = dark, pureBlackDark = false, glass = true, blur = true, glassMaterial = Frosted) {
        val ios = ui.feice.mochi.ios.iosColorScheme(dark, pureBlackDark = false)
        val enabled = monet && MonetAvailable
        val merged = if (enabled) withWallpaperAccents(ios, wallpaperColors(dark, palette)) else ios
        val scheme = ui.feice.mochi.theme.animateMochiColorScheme(merged)
        val controls = ui.feice.mochi.ios.iosControlPalette(dark)
        CompositionLocalProvider(ui.feice.mochi.theme.LocalMochiControlPalette provides
            if (enabled) controls.copy(tabSelected = scheme.primary, switchTrack = scheme.primary) else controls) {
            MochiTheme(colors = scheme, textStyles = MochiTheme.textStyles, shapes = MochiTheme.shapes,
                motionScheme = MochiTheme.motionScheme, materials = MochiTheme.materials, content = content)
        }
    }
}

@Composable
internal fun GlassBackdrop(content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(MochiTheme.colorScheme.background), content = content)
}

@Composable
internal fun Modifier.glassPane(shape: androidx.compose.ui.graphics.Shape = GlassPanelShape, accent: Boolean = false): Modifier =
    background(if (accent) MochiTheme.colorScheme.primaryContainer else MochiTheme.colorScheme.surfaceContainer, shape)

@Composable
internal fun GlassCard(modifier: Modifier = Modifier, shape: androidx.compose.ui.graphics.Shape = GlassPanelShape,
                       featured: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.glassPane(shape, accent = featured), content = content)
}

@Composable
internal fun GlassCard(onClick: () -> Unit, modifier: Modifier = Modifier, shape: androidx.compose.ui.graphics.Shape = GlassPanelShape,
                       content: @Composable ColumnScope.() -> Unit) {
    GlassCard(modifier.clip(shape).clickable(role = Role.Button, onClick = onClick), shape, content = content)
}

@Composable
internal fun GlassButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
                         content: @Composable RowScope.() -> Unit) =
    MochiButton(onClick, modifier, enabled, style = MochiButtonStyle.ProminentGlass, content = content)

@Composable
internal fun GlassSecondaryButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
                                  content: @Composable RowScope.() -> Unit) =
    MochiButton(onClick, modifier, enabled, style = MochiButtonStyle.Tonal, content = content)

@Composable
internal fun GlassTextButton(onClick: () -> Unit, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    MochiButton(onClick, enabled = enabled, style = MochiButtonStyle.Text, content = content)

@Composable
internal fun GlassIconButton(onClick: () -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier,
                             content: @Composable () -> Unit) =
    MochiIconButton(onClick, modifier, enabled, style = MochiButtonStyle.Glass, content = content)

@Composable
internal fun GlassField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
                        label: @Composable (() -> Unit)? = null, singleLine: Boolean = false, minLines: Int = 1,
                        keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
                        leadingIcon: @Composable (() -> Unit)? = null, trailingIcon: @Composable (() -> Unit)? = null) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        label?.invoke()
        MochiTextField(value, onValueChange, Modifier.fillMaxWidth().heightIn(min = if (singleLine) 44.dp else (minLines * 24 + 18).dp),
            singleLine = singleLine, keyboardOptions = keyboardOptions, leading = leadingIcon,
            trailing = trailingIcon, clearButton = trailingIcon == null && singleLine)
    }
}

// The existing form/picker dialogs have live action slots and must not close on arbitrary clicks.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GlassDialog(onDismissRequest: () -> Unit, title: @Composable () -> Unit, text: @Composable () -> Unit,
                         confirmButton: @Composable () -> Unit, dismissButton: @Composable (() -> Unit)? = null,
                         visible: Boolean = true) {
    MochiDialog(visible = visible, onDismissRequest = { if (visible) onDismissRequest() }, title = "",
        actions = kotlinx.collections.immutable.persistentListOf(), dismissOnOutsideTap = true) {
        CompositionLocalProvider(LocalAppTextStyle provides GlassType.headlineSmall) { title() }
        text()
        FlowRow(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            dismissButton?.invoke()
            confirmButton()
        }
    }
}

@Composable
internal fun <T : Any> RetainedDialog(target: T?, content: @Composable (T, Boolean) -> Unit) {
    val reduce = ui.feice.mochi.anim.mochiReduceMotion()
    var last by remember { mutableStateOf(target) }
    SideEffect { if (target != null) last = target }
    LaunchedEffect(target, reduce) {
        if (target == null) {
            if (!reduce) kotlinx.coroutines.delay(650L)
            last = null
        }
    }
    val displayed = target ?: last
    if (displayed != null) key(displayed) { content(displayed, target != null) }
}

@Composable
internal fun <T> AppPageMotion(page: T, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    ui.feice.mochi.effect.content.MochiBlurCrossfade(page, modifier,
        transition = ui.feice.mochi.effect.content.MochiBlurTransitions.Depth,
        contentAlignment = Alignment.TopStart) { shown ->
        val gate = if (shown == page) Modifier else Modifier
            .clearAndSetSemantics { }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            }
        Box(gate) { content(shown) }
    }
}

@Composable
internal fun AppContentVisibility(visible: Boolean, content: @Composable () -> Unit) {
    ui.feice.mochi.effect.content.MochiBlurVisibility(visible,
        transition = ui.feice.mochi.effect.content.MochiBlurTransitions.Subtle,
        contentAlignment = Alignment.TopStart, content = content)
}

@Composable
internal fun GlassProgress(modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) { MochiProgressRing(progress = null, size = 20.dp) }
}

@Composable
internal fun GlassProgress(progress: () -> Float, modifier: Modifier = Modifier) {
    MochiLinearGauge(value = progress(), modifier = modifier, range = 0f..1f)
}

private val LocalAppTextStyle = staticCompositionLocalOf<TextStyle?> { null }

@Composable
internal fun Text(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified,
                  fontSize: TextUnit = TextUnit.Unspecified, fontWeight: FontWeight? = null,
                  textAlign: TextAlign? = null, maxLines: Int = Int.MAX_VALUE, overflow: TextOverflow = TextOverflow.Clip,
                  style: TextStyle = LocalAppTextStyle.current ?: ui.feice.mochi.theme.LocalTextStyle.current) {
    ui.feice.mochi.basic.Text(text, modifier, color = color, style = style.merge(TextStyle(fontSize = fontSize, fontWeight = fontWeight,
        textAlign = textAlign ?: TextAlign.Unspecified)), maxLines = maxLines, overflow = overflow)
}

@Composable
internal fun Icon(imageVector: ImageVector, contentDescription: String?, modifier: Modifier = Modifier,
                  tint: Color = ui.feice.mochi.theme.LocalContentColor.current) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Image(imageVector, contentDescription, Modifier.size(22.dp), colorFilter = ColorFilter.tint(tint))
    }
}

@Composable
internal fun HorizontalDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(MochiTheme.colorScheme.outlineVariant))
}

@Composable
internal fun Checkbox(checked: Boolean, onCheckedChange: (Boolean) -> Unit) = MochiCheckbox(checked, onCheckedChange)

@Composable
internal fun GlassToggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit) = MochiSwitch(checked, onCheckedChange)
