package com.sk55.studio.model

import androidx.annotation.DrawableRes
import androidx.annotation.FontRes

enum class AppTab(val label: String) {
    FACES("Faces"),
    REPLICATE("Replicate"),
    STUDIO("Studio"),
    HEALTH("Health"),
    SK55("SK55")
}

enum class AppThemeId(val label: String, val bgHex: Long, val primaryHex: Long, val isDark: Boolean) {
    CLEAN_LIGHT("Clean Light", 0xFFF4F6FA, 0xFF2563EB, false),
    ROYAL_INDIGO("Royal Indigo", 0xFFF3F2FC, 0xFF4F46E5, false),
    SAGE_BOTANICAL("Sage Botanical", 0xFFF2F7F4, 0xFF059669, false),
    SUNSET_AMBER("Sunset Amber", 0xFFFCF7F0, 0xFFEA580C, false),
    MIDNIGHT_DARK("Midnight Dark", 0xFF0B0F17, 0xFF3B82F6, true);

    companion object {
        fun fromName(name: String?): AppThemeId =
            values().firstOrNull { it.name == name } ?: CLEAN_LIGHT
    }
}

enum class BatteryCompType(val label: String) {
    BAR("Segmented Bar"),
    SPEEDO("Speedometer Gauge + Needle"),
    PERCENT("Percentage Display (%)"),
    NONE("None (Clean Dial)")
}

enum class BarStyle(val label: String) {
    LINEAR("Linear"),
    SLANTED("Slanted"),
    ARC("Arc"),
    VERTICAL("Vertical")
}

enum class DialLayout(val label: String) {
    HYBRID("Hybrid (Analog + Digital)"),
    ANALOG("Analog Only"),
    DIGITAL("Digital Only")
}

enum class HandStyle(val label: String) {
    TITANIUM("HD Titanium"),
    PERFORATED("HD Perforated"),
    AMBER_ARROW("HD Arrow"),
    CAMO_GREEN("HD Camo Green"),
    SKELETON("Skeleton"),
    SWORD("Sword"),
    BATON("Baton"),
    NONE("None")
}

enum class ScaleStyle(val label: String) {
    BATON("Baton"),
    ROMAN("Roman"),
    ARABIC("Arabic"),
    TACHY("Tachy"),
    COMPASS("Compass"),
    MINIMAL("Dots"),
    NONE("None")
}

enum class EdgeComp(val label: String, val shortLabel: String) {
    HR("Heart Rate", "HR"),
    BATTERY("Battery", "BAT"),
    STEPS("Steps", "STP"),
    KCAL("Calories", "KCAL"),
    WEATHER("Weather", "WX"),
    SUN("Sun Times", "SUN"),
    NONE("Empty", "—")
}

data class PartStyle(
    val fontKey: String = "orbitron_700",
    val bold: Boolean = true,
    val italic: Boolean = false,
    val colorHex: Int = 0xFFF8FAFC.toInt(),
    val sizeSp: Int = 36
)

data class EdgeSlots(
    val tl: EdgeComp = EdgeComp.HR,
    val tr: EdgeComp = EdgeComp.KCAL,
    val br: EdgeComp = EdgeComp.STEPS,
    val bl: EdgeComp = EdgeComp.SUN
) {
    fun values(): List<EdgeComp> = listOf(tl, tr, br, bl)

    /** Ensures the same complication never appears twice on the edge dial or center dial. */
    fun deduped(excludeBattery: Boolean): EdgeSlots {
        val used = mutableSetOf<EdgeComp>()
        if (excludeBattery) used.add(EdgeComp.BATTERY)
        val pool = listOf(EdgeComp.HR, EdgeComp.KCAL, EdgeComp.STEPS, EdgeComp.WEATHER, EdgeComp.SUN, EdgeComp.BATTERY)
        fun pick(cur: EdgeComp): EdgeComp {
            if (cur == EdgeComp.NONE) return cur
            if (cur !in used) {
                used.add(cur)
                return cur
            }
            val next = pool.firstOrNull { it !in used } ?: EdgeComp.NONE
            if (next != EdgeComp.NONE) used.add(next)
            return next
        }
        return EdgeSlots(pick(tl), pick(tr), pick(br), pick(bl))
    }
}

data class CustomDialConfig(
    val layout: DialLayout = DialLayout.HYBRID,
    val bgColorHex: Int = 0xFF0F172A.toInt(),
    val isLight: Boolean = false,
    val accentColorHex: Int = 0xFF38BDF8.toInt(),
    val handStyle: HandStyle = HandStyle.TITANIUM,
    val handColorHex: Int? = null,
    val secColorHex: Int? = null,
    val scaleStyle: ScaleStyle = ScaleStyle.BATON,
    val useEdges: Boolean = true,
    val edges: EdgeSlots = EdgeSlots(),
    val compType: BatteryCompType = BatteryCompType.BAR,
    val barStyle: BarStyle = BarStyle.LINEAR,
    val barCount: Int = 10,
    val barBaseColorHex: Int = 0xFF2B3440.toInt(),
    val barProgColorHex: Int = 0xFF22C55E.toInt(),
    val timePart: PartStyle = PartStyle("orbitron_700", bold = true, italic = false, 0xFFF8FAFC.toInt(), 36),
    val datePart: PartStyle = PartStyle("orbitron_700", bold = true, italic = false, 0xFF38BDF8.toInt(), 12),
    val hrPart: PartStyle = PartStyle("rajdhani_700", bold = true, italic = false, 0xFFFB7185.toInt(), 12),
    val stepsPart: PartStyle = PartStyle("rajdhani_700", bold = true, italic = false, 0xFF38BDF8.toInt(), 12),
    val batPart: PartStyle = PartStyle("orbitron_700", bold = true, italic = false, 0xFF22C55E.toInt(), 12),
    val sunPart: PartStyle = PartStyle("rajdhani_700", bold = true, italic = false, 0xFFF59E0B.toInt(), 11),
    val photoUriString: String? = null,
    val dimAlpha: Float = 0.28f,
    val hdKey: String? = null,
    @DrawableRes val bgDrawableRes: Int? = null,
    val overrideFontKey: String? = null,
    val overrideHandStyle: HandStyle? = null
)

enum class BuiltinRenderer {
    HD_IMAGE,
    CREATIVE_TRAIN,
    LIGHT_IVORY,
    LIGHT_AZURE,
    SPORT_MINT,
    SCENE_COTTAGE,
    FESTIVAL_LANTERN,
    RETRO_ARCADE,
    HERO_SHIELD,
    SPACE_ORBIT,
    CUSTOM
}

data class WatchFace(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val tags: List<String>,
    val renderer: BuiltinRenderer,
    @DrawableRes val bgDrawableRes: Int? = null,
    val hdKey: String? = null,
    val accentColorHex: Int = 0xFF38BDF8.toInt(),
    val fontKey: String = "orbitron_700",
    val handStyle: HandStyle = HandStyle.TITANIUM,
    val isLight: Boolean = false,
    val isLcd: Boolean = false,
    val customConfig: CustomDialConfig? = null
)

data class FontOption(
    val key: String,
    val label: String,
    @FontRes val resId: Int,
    val isLcd: Boolean = false,
    val isCursive: Boolean = false
)

data class ExtractedAsset(
    val name: String,
    val detail: String,
    val key: String
)

data class CityInfo(
    val key: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val tempC: Int,
    val condition: String
)

data class SolarInfo(
    val sunrise: String,
    val sunset: String
)

enum class HealthRange(val label: String) {
    DAY("Day"),
    WEEK("Week"),
    MONTH("Month")
}

data class HealthDataset(
    val labels: List<String>,
    val steps: List<Int>,
    val hrMin: List<Int>,
    val hrAvg: List<Int>,
    val hrMax: List<Int>,
    val kcal: List<Int>,
    val spo2: List<Int>
)
