package com.dele.ascend.ui

import android.graphics.Typeface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

/**
 * A theme is a set of colours plus a style.
 * `pro = true` gives the clean look (normal font, no grid, soft borders).
 * `pro = false` gives the sci-fi "System" look (mono font, grid, glowing borders).
 * `art` is the theme's default built-in wallpaper design (see ArtPainter).
 * To add your own, copy one line in [Themes.all], change the id, name and colours, and push.
 */
data class AscendTheme(
    val id: String,
    val name: String,
    val bg: Color,
    val panel: Color,
    val accent: Color,
    val accent2: Color,
    val text: Color,
    val dim: Color,
    val icons: List<Pair<Color, Color>>,
    val light: Boolean = false,
    val pro: Boolean = false,
    val group: String = "Sci-fi",
    val art: Int = 0,
)

private fun c(hex: Long) = Color(0xFF000000 or hex)
private fun g(top: Long, bottom: Long) = c(top) to c(bottom)

/** Builds a gradient pair from one colour, so code-editor palettes stay short. */
private fun one(hex: Long): Pair<Color, Color> {
    val base = c(hex)
    return Color(
        red = (base.red * 1.12f).coerceAtMost(1f), green = (base.green * 1.12f).coerceAtMost(1f),
        blue = (base.blue * 1.12f).coerceAtMost(1f),
    ) to Color(red = base.red * 0.72f, green = base.green * 0.72f, blue = base.blue * 0.72f)
}

private const val PHONE = "Phone styles"
private const val GLASS = "Novrin Glass"
private const val PRO = "Professional"
private const val CODE = "Code editors"
private const val ANIME = "Anime style"
private const val SCIFI = "Sci-fi"

object Themes {
    const val DEFAULT_ID = "dusk"

    val all = listOf(
        // ── Novrin signature (default) ──
        AscendTheme("aevora_dark", "Novrin Night", c(0x0A0C12), c(0x161A24), c(0x8AB4FF), c(0xC7A8FF), c(0xF4F6FB), c(0x9AA3B5),
            listOf(g(0x8AB4FF, 0x4C7BE8), g(0x7FDBCA, 0x3AA68F), g(0xFFC98A, 0xE0913A), g(0xFF9AA8, 0xD9566B), g(0xC7A8FF, 0x8B63E0)),
            pro = true, group = PHONE, art = 8),
        AscendTheme("aevora_light", "Novrin Day", c(0xF2F4F8), c(0xFFFFFF), c(0x3D6BFF), c(0x8B5CF6), c(0x0E1220), c(0x5E6678),
            listOf(g(0x6E93FF, 0x3D6BFF), g(0x45C9A8, 0x1E9478), g(0xFFB45C, 0xE58A1F), g(0xFF7A8C, 0xDB3F57), g(0xA98BFF, 0x7048E8)),
            light = true, pro = true, group = PHONE, art = 4),
        // ── iPad, Lenovo Tab and Surface inspired ──
        AscendTheme("ipad_light", "iPad Light", c(0xEEF1F6), c(0xFFFFFF), c(0x007AFF), c(0x5856D6), c(0x1C1C1E), c(0x6E6E73),
            listOf(g(0x5AC8FA, 0x007AFF), g(0x4CD964, 0x28A745), g(0xFFB340, 0xFF9500), g(0xFF6B60, 0xFF3B30), g(0xC77DFF, 0xAF52DE)), light = true, pro = true, group = PHONE, art = 4),
        AscendTheme("ipad_dark", "iPad Dark", c(0x0B0B0F), c(0x1C1C1E), c(0x0A84FF), c(0x5E5CE6), c(0xFFFFFF), c(0x98989F),
            listOf(g(0x5AC8FA, 0x007AFF), g(0x4CD964, 0x28A745), g(0xFFB340, 0xFF9500), g(0xFF6B60, 0xFF3B30), g(0xC77DFF, 0xAF52DE)), pro = true, group = PHONE, art = 7),
        AscendTheme("tab_light", "Lenovo Tab Light", c(0xEDEFF2), c(0xFFFFFF), c(0xE2231A), c(0x2F6FEB), c(0x16181D), c(0x5C626D),
            listOf(g(0x5AC8FA, 0x007AFF), g(0x4CD964, 0x28A745), g(0xFFB340, 0xFF9500), g(0xFF6B60, 0xFF3B30), g(0xC77DFF, 0xAF52DE)), light = true, pro = true, group = PHONE, art = 4),
        AscendTheme("tab_dark", "Lenovo Tab Dark", c(0x121316), c(0x1E2025), c(0xFF4B42), c(0x5B8DEF), c(0xF1F2F4), c(0x9AA0AA),
            listOf(g(0x5AC8FA, 0x007AFF), g(0x4CD964, 0x28A745), g(0xFFB340, 0xFF9500), g(0xFF6B60, 0xFF3B30), g(0xC77DFF, 0xAF52DE)), pro = true, group = PHONE, art = 7),
        AscendTheme("fluent_light", "Surface Light", c(0xF3F3F3), c(0xFBFBFB), c(0x0067C0), c(0x8764B8), c(0x1A1A1A), c(0x5F5F5F),
            listOf(g(0x5AC8FA, 0x007AFF), g(0x4CD964, 0x28A745), g(0xFFB340, 0xFF9500), g(0xFF6B60, 0xFF3B30), g(0xC77DFF, 0xAF52DE)), light = true, pro = true, group = PHONE, art = 4),
        AscendTheme("fluent_dark", "Surface Dark", c(0x202020), c(0x2B2B2B), c(0x4CC2FF), c(0xB4A0FF), c(0xFFFFFF), c(0xA0A0A0),
            listOf(g(0x5AC8FA, 0x007AFF), g(0x4CD964, 0x28A745), g(0xFFB340, 0xFF9500), g(0xFF6B60, 0xFF3B30), g(0xC77DFF, 0xAF52DE)), pro = true, group = PHONE, art = 7),
        // ── Phone styles (iPhone, Galaxy, Pixel, Honor, Xiaomi inspired) ──
        AscendTheme("ios_light", "iPhone Light", c(0xF2F2F7), c(0xFFFFFF), c(0x007AFF), c(0x5856D6), c(0x000000), c(0x8E8E93),
            listOf(g(0x5AC8FA, 0x007AFF), g(0x4CD964, 0x28A745), g(0xFFB340, 0xFF9500), g(0xFF6B60, 0xFF3B30), g(0xC77DFF, 0xAF52DE)),
            light = true, pro = true, group = PHONE, art = 4),
        AscendTheme("ios_dark", "iPhone Dark", c(0x000000), c(0x1C1C1E), c(0x0A84FF), c(0x5E5CE6), c(0xFFFFFF), c(0x98989F),
            listOf(g(0x64D2FF, 0x0A84FF), g(0x30D158, 0x1F9E43), g(0xFFB340, 0xFF9F0A), g(0xFF6961, 0xFF453A), g(0xDA8FFF, 0xBF5AF2)),
            pro = true, group = PHONE, art = 7),
        AscendTheme("oneui_dark", "Galaxy Dark", c(0x0B0E14), c(0x1B1F27), c(0x3E91FF), c(0x5FD1C1), c(0xF4F6FA), c(0x9AA1AD),
            listOf(g(0x5AA9FF, 0x2F6FE0), g(0x6FD8C8, 0x2E9E8F), g(0xFFB24D, 0xE0801F), g(0xFF7A85, 0xD94452), g(0x9E8CFF, 0x6A55E0)),
            pro = true, group = PHONE, art = 2),
        AscendTheme("oneui_light", "Galaxy Light", c(0xF4F5F7), c(0xFFFFFF), c(0x0381FE), c(0x1FA79A), c(0x101318), c(0x6B7280),
            listOf(g(0x4DA3FF, 0x0367D6), g(0x3CC8B4, 0x1A8C7E), g(0xFFAA3B, 0xE07B12), g(0xFF6B78, 0xD63A49), g(0x8E7BFF, 0x5B45DB)),
            light = true, pro = true, group = PHONE, art = 4),
        AscendTheme("pixel_dark", "Pixel Dark", c(0x111318), c(0x1E2128), c(0xA8C7FA), c(0xC2E7FF), c(0xE3E2E6), c(0x9AA0A6),
            listOf(g(0xA8C7FA, 0x5F8FD9), g(0x9BD8B0, 0x4F9E6C), g(0xF6C177, 0xC98E3A), g(0xF2A7A0, 0xC5675F), g(0xC9B6F2, 0x8E73C9)),
            pro = true, group = PHONE, art = 0),
        AscendTheme("pixel_light", "Pixel Light", c(0xF8F9FF), c(0xFFFFFF), c(0x0B57D0), c(0x00639B), c(0x1B1B1F), c(0x5F6368),
            listOf(g(0x4C8DF6, 0x0B57D0), g(0x34A853, 0x1E7E3C), g(0xFBBC04, 0xE09400), g(0xEA4335, 0xB3261E), g(0x9C6ADE, 0x6B3FB8)),
            light = true, pro = true, group = PHONE, art = 3),
        AscendTheme("magic_dark", "Honor Magic Dark", c(0x120F1F), c(0x221D35), c(0x8C7BFF), c(0xFF8FB8), c(0xF5F2FF), c(0xA49CB8),
            listOf(g(0x9C8BFF, 0x5B49D9), g(0xFF9EC4, 0xD95C8C), g(0x7FD6FF, 0x3A8FD0), g(0xFFC37A, 0xD98A2E), g(0x7FE0B8, 0x34A37A)),
            pro = true, group = PHONE, art = 6),
        AscendTheme("magic_light", "Honor Magic Light", c(0xF5F3FA), c(0xFFFFFF), c(0x5B4BDB), c(0xE0567F), c(0x1A1726), c(0x6F6880),
            listOf(g(0x8C7BFF, 0x5B4BDB), g(0xFF8FB8, 0xE0567F), g(0x5CC2F2, 0x2A86C9), g(0xFFB862, 0xE08626), g(0x5ED3A5, 0x2A9B70)),
            light = true, pro = true, group = PHONE, art = 6),
        AscendTheme("hyper_dark", "Xiaomi Hyper Dark", c(0x0A0C10), c(0x1A1D23), c(0xFF6900), c(0x3482FF), c(0xF2F3F5), c(0x8D939C),
            listOf(g(0xFF8A3D, 0xE05A00), g(0x5C9BFF, 0x2766E0), g(0x4FD18B, 0x23995A), g(0xB98CFF, 0x7D52E0), g(0xFFC845, 0xE09A12)),
            pro = true, group = PHONE, art = 1),
        AscendTheme("hyper_light", "Xiaomi Hyper Light", c(0xF6F7F9), c(0xFFFFFF), c(0xFF6900), c(0x3482FF), c(0x111317), c(0x6B7280),
            listOf(g(0xFF8A3D, 0xE05A00), g(0x5C9BFF, 0x2766E0), g(0x4FD18B, 0x23995A), g(0xB98CFF, 0x7D52E0), g(0xFFC845, 0xE09A12)),
            light = true, pro = true, group = PHONE, art = 4),
        // ── Novrin Glass (command-centre looks) ──
        AscendTheme("midnight_glass", "Midnight Glass", c(0x060B16), c(0x142037), c(0x4E9BFF), c(0x8FD3FF), c(0xF2F6FF), c(0x9AA9C2),
            listOf(g(0x5AA2FF, 0x2457B8), g(0x7FD3FF, 0x2C7FB8), g(0x8F7BFF, 0x4B3DB8), g(0x47D1A0, 0x1E8A64), g(0xF0B65A, 0xB87A1E)),
            pro = true, group = GLASS, art = 8),
        AscendTheme("pro_gold", "Pro Gold", c(0x0D0C0B), c(0x1F1D1B), c(0xD8A46A), c(0xF1D3A9), c(0xF7F2EA), c(0xA99F93),
            listOf(g(0xE3B47C, 0x9C6A35), g(0xC9C1B6, 0x7D756B), g(0xB98A55, 0x6F4C25), g(0x8E9AA6, 0x4C5661), g(0xD8A46A, 0x8A5C2C)),
            pro = true, group = GLASS, art = 1),
        AscendTheme("arctic_glass", "Arctic Glass", c(0xEAF1FA), c(0xFFFFFF), c(0x1E6FE6), c(0x5AA9FF), c(0x0E1B33), c(0x5D6B83),
            listOf(g(0x3C8BFF, 0x1A5BD0), g(0x5AC8FA, 0x2E8FD0), g(0x7C6BFF, 0x4B3DD0), g(0x34C38F, 0x1F8C63), g(0xFF9F43, 0xD0701A)),
            light = true, pro = true, group = GLASS, art = 4),
        // ── Professional ──
        AscendTheme(DEFAULT_ID, "Dusk", c(0x17182E), c(0x292742), c(0xC4CFFF), c(0xE8A9CA), c(0xFCFAFF), c(0xCEC8DF),
            listOf(g(0x8F9AFA, 0x5853A9), g(0xECAAC9, 0xA14F80), g(0x72D5CF, 0x347C8F)), pro = true, group = PRO, art = 8),
        AscendTheme("graphite", "Graphite", c(0x0F1115), c(0x1B1F27), c(0x6EA8FE), c(0x9BB4D6), c(0xECEFF4), c(0x8B94A3),
            listOf(g(0x5B8DEF, 0x3A63C8), g(0x4FB3A5, 0x2E8377), g(0x8F7BE8, 0x6450C4), g(0xE0916B, 0xBD6A45), g(0x6E7A8C, 0x4A5568)), pro = true, group = PRO, art = 0),
        AscendTheme("navy", "Executive Navy", c(0x0A1224), c(0x14213D), c(0xE5B769), c(0x7FA3D9), c(0xF4EFE6), c(0x96A3B8),
            listOf(g(0xE9C27A, 0xB88A3A), g(0x5E86C4, 0x34558F), g(0x4FA5A0, 0x2C736F), g(0xC97B63, 0x9A5140)), pro = true, group = PRO, art = 2),
        AscendTheme("sage", "Slate & Sage", c(0x111614), c(0x1D2622), c(0x8FBFA0), c(0xD9C9A3), c(0xEEF2EE), c(0x93A198),
            listOf(g(0x8FBFA0, 0x5E8F70), g(0xD9BE86, 0xA98C52), g(0x7DA3B8, 0x4F7488), g(0xB58FA6, 0x865F77)), pro = true, group = PRO, art = 3),
        AscendTheme("carbon", "Carbon", c(0x0C0C0D), c(0x19191B), c(0xFF7A45), c(0xC9C9CF), c(0xF2F2F3), c(0x8E8E93),
            listOf(g(0x48484D, 0x2A2A2E), g(0xFF8A5B, 0xD95B2A), g(0x6C6C72, 0x3E3E43)), pro = true, group = PRO, art = 1),
        AscendTheme("ocean", "Deep Ocean", c(0x071A1F), c(0x0F2A32), c(0x4FD1C5), c(0x7CC4F0), c(0xE6F4F4), c(0x86A6AB),
            listOf(g(0x4FD1C5, 0x2A9D94), g(0x63B3ED, 0x3478B8), g(0x7F9CF5, 0x4C63C4), g(0x68D391, 0x3A9D5F)), pro = true, group = PRO, art = 4),
        AscendTheme("rosewood", "Rosewood", c(0x160C10), c(0x26151B), c(0xE8A0A8), c(0xD9B38C), c(0xF7ECEE), c(0xA8939A),
            listOf(g(0xD98A94, 0xA85763), g(0xD9B38C, 0xA67F55), g(0x9A8FC9, 0x675C99), g(0x7FB0A3, 0x4F8073)), pro = true, group = PRO, art = 6),
        AscendTheme("ivory", "Ivory", c(0xF6F3EE), c(0xFFFFFF), c(0x2F5D8A), c(0xB5803A), c(0x1F2328), c(0x6B7078),
            listOf(g(0x4F7FB0, 0x2F5D8A), g(0xC99A55, 0x9C7030), g(0x5E9E8C, 0x3B7566), g(0xB5697A, 0x8A4455)), light = true, pro = true, group = PRO, art = 3),
        AscendTheme("titanium", "Titanium", c(0xECEEF1), c(0xFFFFFF), c(0x3B5BDB), c(0x0CA678), c(0x15181D), c(0x646B75),
            listOf(g(0x5C7CFA, 0x3B5BDB), g(0x20C997, 0x0CA678), g(0xFF922B, 0xE8590C), g(0x868E96, 0x495057)), light = true, pro = true, group = PRO, art = 2),
        AscendTheme("aurora", "Aurora", c(0x07101C), c(0x10202E), c(0x5EEAD4), c(0xA78BFA), c(0xE8F6F5), c(0x8CA3AD),
            listOf(g(0x5EEAD4, 0x2A9D8F), g(0xA78BFA, 0x6D4FD6), g(0x60A5FA, 0x2F6BD0), g(0xF0ABFC, 0xB45FCB)), pro = true, group = PRO, art = 4),
        AscendTheme("sunset", "Sunset", c(0x1A0F1E), c(0x2A1830), c(0xFF8A5C), c(0xF06292), c(0xFFF0EA), c(0xB79CA8),
            listOf(g(0xFF9A6C, 0xE0603A), g(0xF06292, 0xB83A66), g(0xFFC46B, 0xD9902A), g(0x9C7BEA, 0x6A48C4)), pro = true, group = PRO, art = 3),
        AscendTheme("forest", "Forest", c(0x0B1410), c(0x15241C), c(0x7BC47F), c(0xE0C06A), c(0xEDF5EE), c(0x8FA396),
            listOf(g(0x7BC47F, 0x3F8A4A), g(0xE0C06A, 0xAD8B36), g(0x5FB3A3, 0x2F7F72), g(0xC98B5E, 0x96603A)), pro = true, group = PRO, art = 3),
        AscendTheme("mocha", "Mocha", c(0x16110E), c(0x261D18), c(0xD9A066), c(0xA7C4A0), c(0xF5EDE6), c(0xA39488),
            listOf(g(0xD9A066, 0xA66F3A), g(0xA7C4A0, 0x6E9468), g(0xC97F6B, 0x965040), g(0x8FA7C4, 0x5C7699)), pro = true, group = PRO, art = 1),
        AscendTheme("cobalt", "Cobalt", c(0x081226), c(0x0F1E3D), c(0x5B9BFF), c(0xC8DCFF), c(0xEEF4FF), c(0x8EA3C7),
            listOf(g(0x5B9BFF, 0x2C62D6), g(0x7DD3FC, 0x2E90C8), g(0x818CF8, 0x4B52C9), g(0x34D399, 0x12916A)), pro = true, group = PRO, art = 2),
        AscendTheme("blossom", "Blossom", c(0xFBF1F3), c(0xFFFFFF), c(0xD6457A), c(0x7C5CD6), c(0x2A1820), c(0x7C6770),
            listOf(g(0xF06292, 0xC2356B), g(0x9C7BEA, 0x6A48C4), g(0xFFA66B, 0xE06A2A), g(0x5EC4B8, 0x2A9488)), light = true, pro = true, group = PRO, art = 6),

        // ── Code editor palettes ──
        AscendTheme("dracula", "Dracula", c(0x282A36), c(0x343746), c(0xBD93F9), c(0xFF79C6), c(0xF8F8F2), c(0x8A93C2),
            listOf(one(0xBD93F9), one(0xFF79C6), one(0x50FA7B), one(0xFFB86C), one(0x8BE9FD)), pro = true, group = CODE, art = 5),
        AscendTheme("onedark", "One Dark", c(0x282C34), c(0x30353F), c(0x61AFEF), c(0xC678DD), c(0xDCE0E8), c(0x8A919E),
            listOf(one(0x61AFEF), one(0xC678DD), one(0x98C379), one(0xE5C07B), one(0xE06C75)), pro = true, group = CODE, art = 5),
        AscendTheme("monokai", "Monokai", c(0x272822), c(0x34352D), c(0xA6E22E), c(0xF92672), c(0xF8F8F2), c(0x8F8B76),
            listOf(one(0xA6E22E), one(0xF92672), one(0x66D9EF), one(0xFD971F), one(0xAE81FF)), pro = true, group = CODE, art = 5),
        AscendTheme("nord", "Nord", c(0x2E3440), c(0x3B4252), c(0x88C0D0), c(0xB48EAD), c(0xECEFF4), c(0x8C97AE),
            listOf(one(0x88C0D0), one(0x81A1C1), one(0xA3BE8C), one(0xEBCB8B), one(0xB48EAD)), pro = true, group = CODE, art = 4),
        AscendTheme("soldark", "Solarized Dark", c(0x002B36), c(0x073642), c(0x268BD2), c(0x2AA198), c(0xEEE8D5), c(0x93A1A1),
            listOf(one(0x268BD2), one(0x2AA198), one(0xB58900), one(0xD33682), one(0x859900)), pro = true, group = CODE, art = 2),
        AscendTheme("sollight", "Solarized Light", c(0xFDF6E3), c(0xFFFCF2), c(0x268BD2), c(0xCB4B16), c(0x073642), c(0x657B83),
            listOf(one(0x268BD2), one(0x2AA198), one(0xB58900), one(0xD33682), one(0xCB4B16)), light = true, pro = true, group = CODE, art = 2),
        AscendTheme("ghdark", "GitHub Dark", c(0x0D1117), c(0x161B22), c(0x58A6FF), c(0x3FB950), c(0xE6EDF3), c(0x8B949E),
            listOf(one(0x58A6FF), one(0x3FB950), one(0xD29922), one(0xBC8CFF), one(0xF85149)), pro = true, group = CODE, art = 5),
        AscendTheme("tokyonight", "Tokyo Night", c(0x1A1B26), c(0x24283B), c(0x7AA2F7), c(0xBB9AF7), c(0xC0CAF5), c(0x7A82AE),
            listOf(one(0x7AA2F7), one(0xBB9AF7), one(0x9ECE6A), one(0xE0AF68), one(0xF7768E)), pro = true, group = CODE, art = 7),
        AscendTheme("gruvbox", "Gruvbox", c(0x282828), c(0x3C3836), c(0xFABD2F), c(0xFE8019), c(0xEBDBB2), c(0xA89984),
            listOf(one(0xFABD2F), one(0xFE8019), one(0xB8BB26), one(0x83A598), one(0xD3869B)), pro = true, group = CODE, art = 3),
        AscendTheme("catppuccin", "Catppuccin Mocha", c(0x1E1E2E), c(0x313244), c(0xCBA6F7), c(0xF5C2E7), c(0xCDD6F4), c(0x9399B2),
            listOf(one(0xCBA6F7), one(0xF5C2E7), one(0x89B4FA), one(0xA6E3A1), one(0xFAB387)), pro = true, group = CODE, art = 6),
        AscendTheme("vscode", "VS Code Dark+", c(0x1E1E1E), c(0x252526), c(0x3794FF), c(0x4EC9B0), c(0xD4D4D4), c(0x8A8A8A),
            listOf(one(0x3794FF), one(0x4EC9B0), one(0xDCDCAA), one(0xC586C0), one(0xCE9178)), pro = true, group = CODE, art = 5),

        // ── Anime style ──
        AscendTheme("sakura", "Sakura Dusk", c(0x1B1020), c(0x2C1A30), c(0xFF9EC7), c(0xFFD8A8), c(0xFFF0F6), c(0xC49AB0),
            listOf(g(0xFFB3D1, 0xE0679A), g(0xFFD8A8, 0xE0A060), g(0xC9A7FF, 0x8F63D6), g(0x9FD8E0, 0x5AA6B3)), group = ANIME, art = 6),
        AscendTheme("shinobi", "Shinobi Ember", c(0x121212), c(0x1F1A17), c(0xFF7A1A), c(0x3D8BFD), c(0xFFF3E8), c(0xA8968A),
            listOf(g(0xFF9A4A, 0xD9580A), g(0x5AA2FF, 0x2A62C9), g(0xFFD24A, 0xD99A0A), g(0x6E6E6E, 0x3A3A3A)), group = ANIME, art = 1),
        AscendTheme("neotokyo", "Neo Tokyo", c(0x0A0A12), c(0x16162A), c(0xFF2A6D), c(0x05D9E8), c(0xF2F2FF), c(0x8C8CB0),
            listOf(g(0xFF5C8D, 0xD0104A), g(0x3BE8F2, 0x0598A8), g(0xB26BFF, 0x6A22C9), g(0xFFE45C, 0xD9A400)), group = ANIME, art = 5),
        AscendTheme("lantern", "Spirit Lantern", c(0x10141F), c(0x1C2233), c(0xF2A65A), c(0xE85D75), c(0xF7EEDD), c(0xA3A0A8),
            listOf(g(0xF7BC7A, 0xD9802A), g(0xEE7F93, 0xB83A52), g(0x8FB8E0, 0x4F7FB3), g(0xA9D89F, 0x5E9E52)), group = ANIME, art = 7),
        AscendTheme("shrine", "Moonlit Shrine", c(0x0D1021), c(0x1A1F3A), c(0xE8E3D3), c(0xE0525B), c(0xEDEAF6), c(0x8E8FB0),
            listOf(g(0xF0ECE0, 0xB8B2A0), g(0xE87078, 0xB32F3A), g(0x8C9EE0, 0x4C5EB3), g(0xD9C27A, 0xA68B3A)), group = ANIME, art = 7),
        AscendTheme("mecha", "Mecha Pilot", c(0x101418), c(0x1C242B), c(0x9B59FF), c(0x7CFF4F), c(0xEAF2EA), c(0x8A9A8E),
            listOf(g(0xB07EFF, 0x6A2AD9), g(0x9CFF7A, 0x3FB81A), g(0xFF8A3D, 0xD9520A), g(0x8C9AA6, 0x4C5966)), group = ANIME, art = 5),

        // ── Sci-fi "System" ──
        AscendTheme("monarch", "MONARCH BLUE", c(0x02060F), c(0x0A1A36), c(0x4FC3FF), c(0x8B5CF6), c(0xE4F0FF), c(0x8CA6C8),
            listOf(g(0x5CCBFF, 0x1E5FD0), g(0xA78BFA, 0x5B2FD0), g(0x3DE6CE, 0x0E8F8A), g(0x7FB2FF, 0x2B4FB8)), art = 5),
        AscendTheme("ember", "EMBER GLASS", c(0x15171C), c(0x2A2F3B), c(0xFF6B6B), c(0xF6C568), c(0xFFF1EC), c(0xBFAFAC),
            listOf(g(0xF8CC72, 0xB8782E), g(0x62BBF7, 0x2B5FB0), g(0x74E6A6, 0x2FA868), g(0xA9B6C7, 0x56627A)), art = 1),
        AscendTheme("reactor", "REACTOR GOLD", c(0x120406), c(0x2E0B10), c(0xFFC447), c(0xFF4B4B), c(0xFFF3D6), c(0xC9A27A),
            listOf(g(0xFFD564, 0xC7861A), g(0xFF6557, 0xA81818), g(0xFFA654, 0xC2500E)), art = 2),
        AscendTheme("neon", "NEON CITY", c(0x0A0314), c(0x1E0D36), c(0xFF3DCB), c(0x2DE2FF), c(0xF8E8FF), c(0xB79AD0),
            listOf(g(0xFF66DA, 0xB0178F), g(0x57EAFF, 0x1687C2), g(0xAD75FF, 0x5A22C9), g(0xFFDB57, 0xE08A00)), art = 5),
        AscendTheme("emerald", "EMERALD GRID", c(0x020B06), c(0x08281A), c(0x3DFF8B), c(0xB6FF3D), c(0xDFFFE9), c(0x7FB894),
            listOf(g(0x66FFA5, 0x128F4A), g(0xCCFF66, 0x5E9E0E), g(0x47E6C6, 0x0E7F72)), art = 5),
        AscendTheme("steam", "STEAMWORKS", c(0x0B0D0E), c(0x1E2628), c(0xE8935A), c(0x3DD6C6), c(0xF2E9E1), c(0xA39A92),
            listOf(g(0xF2A973, 0xA8531E), g(0x57E4D4, 0x157F78), g(0xC9CED6, 0x6F7885)), art = 2),
    )

    val groups = listOf(PHONE, GLASS, PRO, CODE, ANIME, SCIFI)

    /** "My wallpaper" theme, made from the colours of your own picture (set from settings). */
    var custom by mutableStateOf<AscendTheme?>(null)

    fun byId(id: String): AscendTheme =
        if (id == "custom") custom ?: all[0] else all.firstOrNull { it.id == id } ?: all[0]

    /** Builds a theme from two picked colours (dark or light background). */
    fun fromColours(main: Int, second: Int, light: Boolean): AscendTheme {
        val a = Color(main)
        val b = Color(second)
        val bg = if (light) Color(0xFFF7F5F2).blend(a, 0.06f) else Color(0xFF0B0D12).blend(a, 0.10f)
        val panel = if (light) Color.White else Color(0xFF151922).blend(a, 0.14f)
        return AscendTheme(
            "custom", "My wallpaper", bg, panel, a, b,
            if (light) Color(0xFF1C1F24) else Color(0xFFF2F2F5), if (light) Color(0xFF6A6F78) else Color(0xFF9AA0AA),
            listOf(a.pair(), b.pair(), a.blend(b, 0.5f).pair()), light = light, pro = true, group = "Mine", art = 0,
        )
    }

    private fun Color.blend(o: Color, t: Float) = Color(
        red = red + (o.red - red) * t, green = green + (o.green - green) * t, blue = blue + (o.blue - blue) * t,
    )

    private fun Color.pair(): Pair<Color, Color> = Color(
        red = (red * 1.12f).coerceAtMost(1f), green = (green * 1.12f).coerceAtMost(1f), blue = (blue * 1.12f).coerceAtMost(1f),
    ) to Color(red = red * 0.72f, green = green * 0.72f, blue = blue * 0.72f)
}

/** Font choices shown in settings: id to display name. */
val FONTS = listOf(
    "THEME" to "Theme default", "SANS" to "Clean sans", "CONDENSED" to "Condensed", "LIGHT" to "Light",
    "MEDIUM" to "Medium", "SERIF" to "Serif", "MONO" to "Monospace", "CURSIVE" to "Handwritten",
)

/** The live palette. Everything on screen reads its colours and font from here. */
object Sys {
    var theme by mutableStateOf(Themes.all[0])

    /** Icon size in dp, chosen in settings. */
    var iconSize by mutableIntStateOf(56)
    /** Space around each icon in dp, chosen in settings. */
    var iconGap by mutableIntStateOf(7)
    var font by mutableStateOf("THEME")
    /** Show app names under icons. */
    var labels by mutableStateOf(true)
    /** The phone style preset in use: Novrin, IOS, ONEUI, PIXEL, MAGIC or HYPER. */
    var style by mutableStateOf("Aevora")

    /** Screen width in dp, kept up to date by the home screen (phones ~400, tablets 700–1300). */
    var widthDp by mutableIntStateOf(400)
    var heightDp by mutableIntStateOf(800)
    /** True on a tablet or an unfolded screen. */
    val wide: Boolean get() = widthDp >= 700
    /** A phone-sized screen: the Novrin look folds into one column with a bottom bar. */
    val compact: Boolean get() = widthDp < 600
    /** A tablet held sideways: the home screen splits into two panes. */
    val landscape: Boolean get() = wide && widthDp > heightDp
    /** The Novrin look (side menu or taskbar) is on: pages get the full width beside the menu. */
    var desk by mutableStateOf(false)
    /** Width the home content gets (the right pane when split, or beside the side menu). */
    val contentWidthDp: Int get() = if (desk) (if (compact) widthDp else widthDp - 140) else if (landscape) (widthDp * 0.56f).toInt() else widthDp
    /** Pop-up cards: a clean, nearly opaque frosted card. */
    val Popup: Color get() = if (theme.light) Color(0xFFFCFCFE) else Color(0xFF171B2B)
    /** Icons per row: grows with the screen so tablets get a proper grid, not stretched phone icons. */
    val columns: Int get() {
        val cell = iconSize + 2 * iconGap + 28
        val fit = ((contentWidthDp - 48) / cell).coerceAtLeast(4)
        return if (wide) fit.coerceIn(6, 10) else if (iconSize <= 48) 5 else 4
    }

    val Bg get() = theme.bg
    val Panel get() = theme.panel
    val Cyan get() = theme.accent
    val CyanDim get() = theme.accent.copy(alpha = 0.35f)
    val Violet get() = theme.accent2
    val Text get() = theme.text
    val Dim get() = theme.dim
    val Ok get() = if (theme.light) Color(0xFF0E9F6E) else Color(0xFF34E3A1)
    val Warn get() = if (theme.light) Color(0xFFC96A00) else Color(0xFFFFB454)
    val Bad get() = if (theme.light) Color(0xFFC92A2A) else Color(0xFFFF6B6B)

    fun family(id: String): FontFamily = when (id) {
        "SANS" -> FontFamily.SansSerif
        "CONDENSED" -> FontFamily(Typeface.create("sans-serif-condensed", Typeface.NORMAL))
        "LIGHT" -> FontFamily(Typeface.create("sans-serif-light", Typeface.NORMAL))
        "MEDIUM" -> FontFamily(Typeface.create("sans-serif-medium", Typeface.NORMAL))
        "SERIF" -> FontFamily.Serif
        "MONO" -> FontFamily.Monospace
        "CURSIVE" -> FontFamily.Cursive
        else -> FontFamily.Default
    }

    /** Headline / number font: the theme's own unless you picked one. */
    val Mono: FontFamily
        get() = if (font == "THEME") (if (theme.pro) FontFamily.Default else FontFamily.Monospace) else family(font)

    /** Body text font. */
    val Body: FontFamily get() = if (font == "THEME") FontFamily.Default else family(font)

    /** Section headings: "◆ TITLE" in sci-fi themes, plain "Title" in the others. */
    fun heading(s: String): String = if (theme.pro) s else "◆ $s"
}
