package hk.xbu.mcdl

import androidx.compose.ui.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import ui.feice.mochi.ios.iosColorScheme
import ui.feice.mochi.theme.darkColorScheme

class MonetPaletteTest {
    @Test fun wallpaperAccentsKeepIosDarkLayersAndSemanticError() {
        val ios = iosColorScheme(isDark = true, pureBlackDark = false)
        val wallpaper = darkColorScheme().copy(primary = Color(0xFFA4CC78), secondary = Color(0xFF98CAC0),
            tertiary = Color(0xFFEAC7A4), primaryContainer = Color(0xFF32481D), onPrimaryContainer = Color(0xFFDBF4B7))
        val result = withWallpaperAccents(ios, wallpaper)
        assertEquals(wallpaper.primary, result.primary)
        assertEquals(wallpaper.primary, result.surfaceTint)
        assertEquals(wallpaper.secondary, result.secondary)
        assertEquals(wallpaper.tertiary, result.tertiary)
        assertEquals(wallpaper.onPrimaryContainer, result.onPrimaryContainer)
        assertEquals(ios.background, result.background)
        assertEquals(ios.surfaceContainerHigh, result.surfaceContainerHigh)
        assertEquals(ios.onSurface, result.onSurface)
        assertEquals(ios.error, result.error)
        assertNotEquals(Color.Black, result.background)
    }

    @Test fun palettePreferencesRoundTripAndFallback() {
        assertEquals(MonetPalette.System, MonetPalette.fromPreference(null))
        assertEquals(MonetPalette.System, MonetPalette.fromPreference("obsolete"))
        MonetPalette.entries.forEach { assertEquals(it, MonetPalette.fromPreference(it.name)) }
        assertEquals(4, MonetPalette.entries.mapNotNull { it.style }.distinct().size)
    }
}
