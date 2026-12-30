package com.sk55.studio.data

import com.sk55.studio.R
import com.sk55.studio.model.*
import java.util.Calendar
import kotlin.math.*

object Catalog {
    // 'All' is always first, 'Favorites' is always second!
    val CATEGORIES = listOf(
        "All",
        "Favorites",
        "Creative Motion",
        "Rugged 3D",
        "Classic & Luxury",
        "Sports Stats",
        "Live Scenes",
        "Festival",
        "Retro Games",
        "Hero Comics",
        "Space & Sci-Fi",
        "Replicated",
        "Custom"
    )

    val FONTS = listOf(
        FontOption("orbitron_700", "Orbitron Bold", R.font.orbitron_700),
        FontOption("orbitron_900", "Orbitron Black", R.font.orbitron_900),
        FontOption("great_vibes_400", "Great Vibes (Cursive)", R.font.great_vibes_400, isCursive = true),
        FontOption("dancing_script_700", "Dancing Script (Cursive)", R.font.dancing_script_700, isCursive = true),
        FontOption("playfair_display_700", "Playfair Display", R.font.playfair_display_700),
        FontOption("playfair_display_700_it", "Playfair Italic", R.font.playfair_display_700_it),
        FontOption("dseg7_bold", "DSEG7 Classic LCD", R.font.dseg7_bold, isLcd = true),
        FontOption("dseg7_bold_it", "DSEG7 Italic LCD", R.font.dseg7_bold_it, isLcd = true),
        FontOption("dseg7_modern_bold", "DSEG7 Modern LCD", R.font.dseg7_modern_bold, isLcd = true),
        FontOption("dseg14_bold", "DSEG14 Alpha LCD", R.font.dseg14_bold, isLcd = true),
        FontOption("oxanium_700", "Oxanium Bold", R.font.oxanium_700),
        FontOption("oxanium_800", "Oxanium ExtraBold", R.font.oxanium_800),
        FontOption("rajdhani_600", "Rajdhani SemiBold", R.font.rajdhani_600),
        FontOption("rajdhani_700", "Rajdhani Bold", R.font.rajdhani_700),
        FontOption("audiowide_400", "Audiowide", R.font.audiowide_400),
        FontOption("black_ops_one_400", "Black Ops One", R.font.black_ops_one_400),
        FontOption("bungee_400", "Bungee 3D", R.font.bungee_400),
        FontOption("russo_one_400", "Russo One", R.font.russo_one_400),
        FontOption("chakra_petch_600", "Chakra Petch 600", R.font.chakra_petch_600),
        FontOption("chakra_petch_700", "Chakra Petch 700", R.font.chakra_petch_700),
        FontOption("aldrich_400", "Aldrich", R.font.aldrich_400),
        FontOption("iceland_400", "Iceland", R.font.iceland_400),
        FontOption("michroma_400", "Michroma", R.font.michroma_400),
        FontOption("oswald_600", "Oswald SemiBold", R.font.oswald_600),
        FontOption("oswald_700", "Oswald Bold", R.font.oswald_700),
        FontOption("quantico_700", "Quantico Bold", R.font.quantico_700),
        FontOption("saira_condensed_600", "Saira Condensed 600", R.font.saira_condensed_600),
        FontOption("saira_condensed_700", "Saira Condensed 700", R.font.saira_condensed_700),
        FontOption("saira_condensed_800", "Saira Condensed 800", R.font.saira_condensed_800),
        FontOption("share_tech_mono_400", "Share Tech Mono", R.font.share_tech_mono_400),
        FontOption("teko_600", "Teko SemiBold", R.font.teko_600),
        FontOption("teko_700", "Teko Bold", R.font.teko_700),
        FontOption("tomorrow_700", "Tomorrow Bold", R.font.tomorrow_700),
        FontOption("tomorrow_700_it", "Tomorrow Italic", R.font.tomorrow_700_it)
    )

    val DEFAULT_FAVORITES = setOf("titanium-mech", "cyan-tactical", "express-loop", "cottage-horizon")

    val WATCH_FACES = listOf(
        // Creative Motion
        WatchFace(
            id = "express-loop",
            name = "Express Loop 60",
            category = "Creative Motion",
            description = "Daylight meadow railway, classic cursive time & long 6-car train orbiting as the second hand",
            tags = listOf("LIGHT", "TRAIN", "60S"),
            renderer = BuiltinRenderer.CREATIVE_TRAIN,
            accentColorHex = 0xFFDC2626.toInt(),
            fontKey = "great_vibes_400",
            isLight = true
        ),
        // Light & Bright Classic / Sport Faces
        WatchFace(
            id = "ivory-heritage",
            name = "Ivory Heritage",
            category = "Classic & Luxury",
            description = "Warm cream sunburst dial, sapphire sword hands & classic cursive wordmark",
            tags = listOf("LIGHT", "CLASSIC", "BAT"),
            renderer = BuiltinRenderer.LIGHT_IVORY,
            accentColorHex = 0xFF1E3A8A.toInt(),
            fontKey = "great_vibes_400",
            handStyle = HandStyle.SWORD,
            isLight = true
        ),
        WatchFace(
            id = "azure-daybreak",
            name = "Azure Daybreak",
            category = "Classic & Luxury",
            description = "Bright sky-white dial with dual speedometer gauges (BAT % & live HR BPM)",
            tags = listOf("LIGHT", "SPEEDO", "HR"),
            renderer = BuiltinRenderer.LIGHT_AZURE,
            accentColorHex = 0xFF0369A1.toInt(),
            fontKey = "playfair_display_700",
            handStyle = HandStyle.BATON,
            isLight = true
        ),
        WatchFace(
            id = "glacier-mint",
            name = "Glacier Mint",
            category = "Sports Stats",
            description = "Frosted pearl & mint dial, crisp high-contrast digits & dual progress arcs",
            tags = listOf("LIGHT", "STEPS", "HR"),
            renderer = BuiltinRenderer.SPORT_MINT,
            accentColorHex = 0xFF059669.toInt(),
            fontKey = "oxanium_800",
            isLight = true
        ),
        // Live Scenes
        WatchFace(
            id = "cottage-horizon",
            name = "Cottage Horizon",
            category = "Live Scenes",
            description = "Dynamic time-of-day sky, sun/moon arc, cozy house lights & live weather",
            tags = listOf("LIVE", "WX", "SUN"),
            renderer = BuiltinRenderer.SCENE_COTTAGE,
            accentColorHex = 0xFFF59E0B.toInt(),
            fontKey = "rajdhani_700"
        ),
        // 13 Photorealistic HD Clean-Extracted 3D Rugged Faces (1:1 port of v9 HTML preview!)
        WatchFace(
            id = "titanium-mech",
            name = "Titanium Mech 3D",
            category = "Rugged 3D",
            description = "HD carbon weave, bolted drum, DSEG7 LCD, lime goal & skeleton hands",
            tags = listOf("HD", "3D", "LCD"),
            renderer = BuiltinRenderer.HD_IMAGE,
            bgDrawableRes = R.drawable.bg_titanium_mech_360,
            hdKey = "titanium_mech",
            accentColorHex = 0xFFA3E635.toInt(),
            fontKey = "dseg7_bold",
            handStyle = HandStyle.TITANIUM,
            isLcd = true
        ),
        WatchFace(
            id = "cyan-tactical",
            name = "Cyan Tactical Pro",
            category = "Rugged 3D",
            description = "Electric cyan arched LCD, cratered moon, perforated hands & PWR bar",
            tags = listOf("HD", "CYAN", "3D"),
            renderer = BuiltinRenderer.HD_IMAGE,
            bgDrawableRes = R.drawable.bg_cyan_tactical_360,
            hdKey = "cyan_tactical",
            accentColorHex = 0xFF22D3EE.toInt(),
            fontKey = "chakra_petch_700",
            handStyle = HandStyle.PERFORATED
        ),
        WatchFace(
            id = "amber-turbine",
            name = "Amber Turbine 3D",
            category = "Rugged 3D",
            description = "Hex-mesh brushed steel, glowing amber batons, triple dials & arrow hands",
            tags = listOf("HD", "AMBER", "3D"),
            renderer = BuiltinRenderer.HD_IMAGE,
            bgDrawableRes = R.drawable.bg_amber_turbine_360,
            hdKey = "amber_turbine",
            accentColorHex = 0xFFF59E0B.toInt(),
            fontKey = "chakra_petch_700",
            handStyle = HandStyle.AMBER_ARROW
        ),
        WatchFace(
            id = "carbon-matrix",
            name = "Carbon Matrix LCD",
            category = "Rugged 3D",
            description = "12-month titanium bezel, moonphase, blue HR gauge & DSEG7 italic LCD",
            tags = listOf("HD", "LCD", "MOON"),
            renderer = BuiltinRenderer.HD_IMAGE,
            bgDrawableRes = R.drawable.bg_carbon_matrix_360,
            hdKey = "carbon_matrix",
            accentColorHex = 0xFF22C55E.toInt(),
            fontKey = "dseg7_bold_it",
            handStyle = HandStyle.NONE,
            isLcd = true
        ),
        WatchFace(
            id = "slate-instrument",
            name = "Slate Instrument",
            category = "Rugged 3D",
            description = "Twin brushed curved gauges, drum date, tall Teko clock & rainbow goal bar",
            tags = listOf("HD", "GAUGE", "3D"),
            renderer = BuiltinRenderer.HD_IMAGE,
            bgDrawableRes = R.drawable.bg_slate_instrument_360,
            hdKey = "slate_instrument",
            accentColorHex = 0xFFDC2626.toInt(),
            fontKey = "teko_700",
            handStyle = HandStyle.NONE
        ),
        WatchFace(
            id = "aqua-split",
            name = "Aqua Split 3D",
            category = "Sports Stats",
            description = "Glowing aqua vertical 14-seg LCD bay, gauges & left armor wedge",
            tags = listOf("HD", "AQUA", "LCD"),
            renderer = BuiltinRenderer.HD_IMAGE,
            bgDrawableRes = R.drawable.bg_aqua_split_360,
            hdKey = "aqua_split",
            accentColorHex = 0xFF5EEAD4.toInt(),
            fontKey = "dseg14_bold",
            handStyle = HandStyle.NONE,
            isLcd = true
        ),
        WatchFace(
            id = "camo-ranger",
            name = "Camo Ranger HD",
            category = "Rugged 3D",
            description = "Olive tactical dial, bevelled camo wing, green skeleton hands & meters",
            tags = listOf("HD", "CAMO", "3D"),
            renderer = BuiltinRenderer.HD_IMAGE,
            bgDrawableRes = R.drawable.bg_camo_ranger_360,
            hdKey = "camo_ranger",
            accentColorHex = 0xFF22C55E.toInt(),
            fontKey = "michroma_400",
            handStyle = HandStyle.CAMO_GREEN
        ),
        WatchFace(
            id = "chrono-curve",
            name = "Chrono Curve HD",
            category = "Classic & Luxury",
            description = "Curved weekday track, perforated plate, 20-seg battery & goal arc",
            tags = listOf("HD", "CURVE", "3D"),
            renderer = BuiltinRenderer.HD_IMAGE,
            bgDrawableRes = R.drawable.bg_chrono_curve_360,
            hdKey = "chrono_curve",
            accentColorHex = 0xFFEF4444.toInt(),
            fontKey = "oxanium_700",
            handStyle = HandStyle.NONE
        ),
        WatchFace(
            id = "cyber-16seg",
            name = "Cyber 16-Seg HD",
            category = "Space & Sci-Fi",
            description = "Matte-black riveted bezel, curved gauge & huge 14-seg LCD digits",
            tags = listOf("HD", "16SEG", "LCD"),
            renderer = BuiltinRenderer.HD_IMAGE,
            bgDrawableRes = R.drawable.bg_cyber_16seg_360,
            hdKey = "cyber_16seg",
            accentColorHex = 0xFFE2E8F0.toInt(),
            fontKey = "dseg14_bold",
            handStyle = HandStyle.NONE,
            isLcd = true
        ),
        WatchFace(
            id = "matrix-world",
            name = "Matrix World LCD",
            category = "Space & Sci-Fi",
            description = "World map, orange segmented battery ring & italic DSEG7 LCD",
            tags = listOf("HD", "LCD", "MAP"),
            renderer = BuiltinRenderer.HD_IMAGE,
            bgDrawableRes = R.drawable.bg_matrix_world_360,
            hdKey = "matrix_world",
            accentColorHex = 0xFFEA580C.toInt(),
            fontKey = "dseg7_bold_it",
            handStyle = HandStyle.NONE,
            isLcd = true
        ),
        WatchFace(
            id = "redline-stack",
            name = "Redline Stack HD",
            category = "Sports Stats",
            description = "Triple glowing arc gauges & tall slanted sports digital time",
            tags = listOf("HD", "SPORT", "3D"),
            renderer = BuiltinRenderer.HD_IMAGE,
            bgDrawableRes = R.drawable.bg_redline_stack_360,
            hdKey = "redline_stack",
            accentColorHex = 0xFF7DD3FC.toInt(),
            fontKey = "saira_condensed_700",
            handStyle = HandStyle.NONE
        ),
        WatchFace(
            id = "silver-deck",
            name = "Silver Deck HD",
            category = "Classic & Luxury",
            description = "Perforated silver metallic plate, bolted bat/HR dials & route bar",
            tags = listOf("HD", "STEEL", "LCD"),
            renderer = BuiltinRenderer.HD_IMAGE,
            bgDrawableRes = R.drawable.bg_silver_deck_360,
            hdKey = "silver_deck",
            accentColorHex = 0xFF14B8A6.toInt(),
            fontKey = "orbitron_700",
            handStyle = HandStyle.NONE,
            isLight = true
        ),
        WatchFace(
            id = "tactical-camo",
            name = "Tactical Camo LCD",
            category = "Rugged 3D",
            description = "Dark camo scanlines, olive steel frame, POWER/10K bars & cream bay",
            tags = listOf("HD", "LCD", "CAMO"),
            renderer = BuiltinRenderer.HD_IMAGE,
            bgDrawableRes = R.drawable.bg_tactical_camo_360,
            hdKey = "tactical_camo",
            accentColorHex = 0xFFEEE4C4.toInt(),
            fontKey = "dseg7_bold",
            handStyle = HandStyle.NONE,
            isLcd = true
        ),
        // Category showcase dials
        WatchFace(
            id = "lantern-glow",
            name = "Lantern Glow",
            category = "Festival",
            description = "Warm floating marigold mandala & festive golden sparkle",
            tags = listOf("FESTIVAL", "GLOW", "BAT"),
            renderer = BuiltinRenderer.FESTIVAL_LANTERN,
            accentColorHex = 0xFFF59E0B.toInt(),
            fontKey = "playfair_display_700"
        ),
        WatchFace(
            id = "retro-arcade",
            name = "Pixel Arcade 84",
            category = "Retro Games",
            description = "Nostalgic neon CRT scoreframe & segmented pixel counters",
            tags = listOf("RETRO", "NEON", "STEPS"),
            renderer = BuiltinRenderer.RETRO_ARCADE,
            accentColorHex = 0xFFEC4899.toInt(),
            fontKey = "bungee_400"
        ),
        WatchFace(
            id = "hero-shield",
            name = "Aegis Star",
            category = "Hero Comics",
            description = "Concentric anodized metallic shield inspired by classic comic icons",
            tags = listOf("COMIC", "BOLD", "HR"),
            renderer = BuiltinRenderer.HERO_SHIELD,
            accentColorHex = 0xFFEF4444.toInt(),
            fontKey = "orbitron_900",
            handStyle = HandStyle.SWORD
        ),
        WatchFace(
            id = "space-orbit",
            name = "Orbital Halo",
            category = "Space & Sci-Fi",
            description = "Glowing planetary ring telemetry & deep-space chrono markers",
            tags = listOf("SPACE", "ORBIT", "SUN"),
            renderer = BuiltinRenderer.SPACE_ORBIT,
            accentColorHex = 0xFF38BDF8.toInt(),
            fontKey = "audiowide_400"
        )
    )

    val CITIES = listOf(
        CityInfo("bengaluru", "Bengaluru", 12.9716, 77.5946, 24, "Partly Cloudy"),
        CityInfo("mumbai", "Mumbai", 19.0760, 72.8777, 29, "Clear"),
        CityInfo("delhi", "New Delhi", 28.6139, 77.2090, 19, "Rain Showers"),
        CityInfo("hyderabad", "Hyderabad", 17.3850, 78.4867, 26, "Sunny"),
        CityInfo("chennai", "Chennai", 13.0827, 80.2707, 28, "Thunderstorm"),
        CityInfo("kolkata", "Kolkata", 22.5726, 88.3639, 25, "Cloudy"),
        CityInfo("pune", "Pune", 18.5204, 73.8567, 23, "Clear")
    )

    val BG_SWATCHES = listOf(
        0xFF090D14.toInt() to "Obsidian",
        0xFF111827.toInt() to "Carbon",
        0xFF0F2A4A.toInt() to "Navy",
        0xFF064E3B.toInt() to "Emerald",
        0xFFF8FAFC.toInt() to "White",
        0xFFF3EAD8.toInt() to "Ivory",
        0xFFE0F2FE.toInt() to "Sky",
        0xFFECFDF5.toInt() to "Mint"
    )

    fun fontByKey(key: String): FontOption = FONTS.firstOrNull { it.key == key } ?: FONTS.first()

    fun isLightColor(argb: Int): Boolean {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return (0.299 * r + 0.587 * g + 0.114 * b) / 255.0 > 0.58
    }

    /** Computes realistic local sunrise/sunset times for a city. */
    fun calcSolarTimes(city: CityInfo, calendar: Calendar = Calendar.getInstance()): SolarInfo {
        val dayOfYear = calendar.get(Calendar.DAY_OF_YEAR)
        val gamma = 2.0 * PI / 365.0 * (dayOfYear - 1)
        val decl = 0.006918 - 0.399912 * cos(gamma) + 0.070257 * sin(gamma) -
            0.006758 * cos(2 * gamma) + 0.000907 * sin(2 * gamma)
        val latRad = Math.toRadians(city.lat)
        val cosH = (cos(Math.toRadians(90.833)) / (cos(latRad) * cos(decl)) - tan(latRad) * tan(decl))
            .coerceIn(-1.0, 1.0)
        val haHours = Math.toDegrees(acos(cosH)) / 15.0
        val solarNoon = 12.0 + (82.5 - city.lon) / 15.0 // IST meridian offset
        fun fmt(h: Double): String {
            val totalMin = ((h * 60.0).roundToInt() + 1440) % 1440
            return "%02d:%02d".format(totalMin / 60, totalMin % 60)
        }
        return SolarInfo(fmt(solarNoon - haHours), fmt(solarNoon + haHours))
    }

    fun healthData(range: HealthRange, todaySteps: Int): HealthDataset = when (range) {
        HealthRange.DAY -> HealthDataset(
            labels = listOf("12a", "3a", "6a", "9a", "12p", "3p", "6p", "9p"),
            steps = listOf(0, 0, 210, 1420, 2180, 1890, 901, maxOf(0, todaySteps - 6601)),
            hrMin = listOf(56, 54, 58, 66, 68, 65, 62, 60),
            hrAvg = listOf(60, 58, 64, 78, 82, 76, 73, 68),
            hrMax = listOf(68, 64, 76, 108, 114, 98, 92, 80),
            kcal = listOf(12, 10, 38, 118, 152, 92, 55, 22),
            spo2 = listOf(98, 97, 98, 99, 98, 98, 99, 98)
        )
        HealthRange.WEEK -> HealthDataset(
            labels = listOf("24 Dec", "25 Dec", "26 Dec", "27 Dec", "28 Dec", "29 Dec", "30 Dec"),
            steps = listOf(7420, 8190, 6240, 9480, 7850, 10240, todaySteps),
            hrMin = listOf(55, 56, 57, 54, 56, 53, 55),
            hrAvg = listOf(72, 74, 71, 76, 73, 75, 73),
            hrMax = listOf(122, 128, 115, 142, 126, 148, 118),
            kcal = listOf(420, 468, 360, 545, 448, 592, (todaySteps * 0.062).roundToInt()),
            spo2 = listOf(98, 98, 97, 99, 98, 99, 98)
        )
        HealthRange.MONTH -> HealthDataset(
            labels = listOf("Wk 1 (1–7)", "Wk 2 (8–14)", "Wk 3 (15–21)", "Wk 4 (22–30)"),
            steps = listOf(52400, 58100, 49600, 56020 + todaySteps),
            hrMin = listOf(54, 53, 55, 54),
            hrAvg = listOf(73, 74, 72, 73),
            hrMax = listOf(145, 151, 139, 148),
            kcal = listOf(3120, 3440, 2910, 3360),
            spo2 = listOf(98, 98, 98, 98)
        )
    }
}
