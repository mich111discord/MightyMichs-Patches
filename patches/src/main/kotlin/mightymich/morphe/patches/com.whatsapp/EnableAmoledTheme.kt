package mightymich.morphe.patches.com.whatsapp

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.util.asSequence
import org.w3c.dom.Element

/**
 * Black AMOLED theme for WhatsApp (issue #54).
 *
 * Forces night/dark preference where possible and rewrites common surface /
 * background color resources to pure black (#FF000000) so OLED panels can
 * turn pixels off. Not a full redesign — accent colors and media stay intact.
 *
 * Experimental: resource names drift between builds; soft where possible.
 */
@Suppress("unused")
val enableAmoledThemeResourcePatch = resourcePatch(
    name = "Black AMOLED theme (resources)",
    description = "Sets common background / surface colors to pure black for OLED. " +
        "Pairs with the night-mode gate patch. Experimental.",
    default = false,
) {
    compatibleWith(WhatsAppCompatibility.WHATSAPP)

    execute {
        val pureBlack = "#FF000000"
        // Names commonly used for chat list / conversation chrome across WA builds
        val blackKeys = setOf(
            "primary_surface",
            "primary_surface_elevation",
            "secondary_surface",
            "tertiary_surface",
            "background",
            "background_color",
            "windowBackground",
            "conversation_background",
            "conversation_row_background",
            "panel_background",
            "list_background",
            "chat_background",
            "wds_color_background",
            "wds_color_surface",
            "colorSurface",
            "colorBackground",
            "color_background",
            "color_surface",
        )
        document("res/values/colors.xml")?.documentElement?.childNodes?.asSequence()?.forEach { node ->
            if (node is Element && node.tagName == "color") {
                val name = node.getAttribute("name") ?: return@forEach
                val lower = name.lowercase()
                if (blackKeys.any { lower.contains(it.lowercase()) } ||
                    (lower.contains("background") && !lower.contains("status") &&
                        !lower.contains("accent") && !lower.contains("green"))
                ) {
                    if (lower.contains("accent") || lower.contains("primary_green") ||
                        lower.contains("green") && !lower.contains("background")
                    ) {
                        return@forEach
                    }
                    node.textContent = pureBlack
                }
            }
        }
        document("res/values-night/colors.xml")?.documentElement?.childNodes?.asSequence()?.forEach { node ->
            if (node is Element && node.tagName == "color") {
                val name = node.getAttribute("name") ?: return@forEach
                val lower = name.lowercase()
                if (blackKeys.any { lower.contains(it.lowercase()) } ||
                    lower.contains("background") || lower.contains("surface")
                ) {
                    if (lower.contains("accent") || lower.contains("primary_green")) return@forEach
                    node.textContent = pureBlack
                }
            }
        }
    }
}

@Suppress("unused")
val enableAmoledThemeBytecodePatch = bytecodePatch(
    name = "Black AMOLED theme (night mode)",
    description = "Forces night / dark mode preference gates for AMOLED black theme. Experimental.",
    default = false,
) {
    compatibleWith(WhatsAppCompatibility.WHATSAPP)

    execute {
        val returnTrue = """
            const/4 v0, 0x1
            return v0
        """
        val returnFalse = """
            const/4 v0, 0x0
            return v0
        """
        var hits = 0
        val seen = mutableSetOf<String>()
        val markers = listOf(
            "night_mode",
            "NightMode",
            "isNightMode",
            "dark_mode",
            "DarkMode",
            "ThemePreference",
            "AppTheme",
            "FORCE_DARK",
            "ui_mode",
            "UiModeManager",
        )
        for (marker in markers) {
            val defs = try {
                classDefByStrings(marker)
            } catch (_: Exception) {
                emptyList()
            }
            for (def in defs) {
                if (!seen.add(def.type)) continue
                val t = def.type
                if (t.startsWith("Landroid") || t.startsWith("Landroidx") ||
                    t.startsWith("Ljava") || t.startsWith("Lkotlin")
                ) {
                    continue
                }
                if (AccessFlags.INTERFACE.isSet(def.accessFlags)) continue
                val clazz = try {
                    mutableClassDefBy(def)
                } catch (_: Exception) {
                    continue
                }
                for (method in clazz.methods) {
                    if (AccessFlags.ABSTRACT.isSet(method.accessFlags)) continue
                    if (method.returnType != "Z") continue
                    if (method.parameterTypes.size > 1) continue
                    val nl = method.name.lowercase()
                    try {
                        if (nl.contains("night") || nl.contains("dark") ||
                            nl.contains("amoled") || nl.contains("blacktheme")
                        ) {
                            if (nl.contains("light") || nl.contains("day")) {
                                method.addInstructions(0, returnFalse)
                            } else {
                                method.addInstructions(0, returnTrue)
                            }
                            hits++
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }
        // Soft-success
    }
}
