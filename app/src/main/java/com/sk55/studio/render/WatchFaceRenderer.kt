package com.sk55.studio.render

import android.content.Context
import android.graphics.*
import android.net.Uri
import androidx.core.content.res.ResourcesCompat
import com.sk55.studio.data.Catalog
import com.sk55.studio.model.*
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.*

data class LiveWatchState(
    val battery: Int = 60,
    val steps: Int = 6601,
    val hr: Int = 73,
    val kcal: Int = 412,
    val tempC: Int = 24,
    val tempUnit: String = "C",
    val solar: SolarInfo = SolarInfo("06:40", "18:03"),
    val showSecondHand: Boolean = true,
    val weather: String = "cloudy",
    val stepTarget: Int = 8000
) {
    val tempDisplay: String
        get() = if (tempUnit == "F") "${(tempC * 9 / 5) + 32}°F" else "${tempC}°C"
}

/**
 * 1:1 Native 360×360 Android Canvas Renderer for Kalobee SK55 Design Studio.
 * Ports exact coordinates, fonts, colors, slanted LCD digits, sub-dial pointers,
 * dynamic progress bars, and HD skeleton hands from the v9 preview so Gallery,
 * Studio Edit, Hero Preview, and wotaXXXX BLE export match identically!
 */
object WatchFaceRenderer {
    private val typefaceCache = ConcurrentHashMap<String, Typeface>()
    private val bitmapCache = ConcurrentHashMap<Int, Bitmap>()
    private val uriCache = ConcurrentHashMap<String, Bitmap>()

    fun getTypeface(ctx: Context, fontKey: String, bold: Boolean = false, italic: Boolean = false): Typeface {
        val base = typefaceCache.getOrPut(fontKey) {
            val opt = Catalog.fontByKey(fontKey)
            runCatching { ResourcesCompat.getFont(ctx, opt.resId) }.getOrNull() ?: Typeface.DEFAULT_BOLD
        }
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return if (style == Typeface.NORMAL) base else Typeface.create(base, style)
    }

    private fun getBgBitmap(ctx: Context, resId: Int): Bitmap? {
        bitmapCache[resId]?.let { return it }
        return runCatching {
            val raw = BitmapFactory.decodeResource(ctx.resources, resId) ?: return null
            val scaled = Bitmap.createScaledBitmap(raw, 360, 360, true)
            bitmapCache[resId] = scaled
            scaled
        }.getOrNull()
    }

    fun getUriBitmap(ctx: Context, uriStr: String): Bitmap? = uriCache[uriStr] ?: runCatching {
        ctx.contentResolver.openInputStream(Uri.parse(uriStr))?.use { stream ->
            val raw = BitmapFactory.decodeStream(stream) ?: return@runCatching null
            val scaled = cropCenterSquare(raw, 360)
            uriCache[uriStr] = scaled
            scaled
        }
    }.getOrNull()

    fun cropCenterSquare(src: Bitmap, size: Int): Bitmap {
        val side = minOf(src.width, src.height)
        val x = (src.width - side) / 2
        val y = (src.height - side) / 2
        val sq = Bitmap.createBitmap(src, x, y, side, side)
        return Bitmap.createScaledBitmap(sq, size, size, true)
    }

    fun renderToBitmap(
        ctx: Context,
        face: WatchFace,
        state: LiveWatchState,
        size: Int = 360,
        cal: Calendar = Calendar.getInstance(),
        overridePhoto: Bitmap? = null
    ): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val scale = size / 360f
        canvas.save()
        canvas.scale(scale, scale)
        drawFace(ctx, canvas, face, state, cal, overridePhoto)
        canvas.restore()
        return bmp
    }

    private data class TimeSnap(
        val hh: String, val mm: String, val ss: String,
        val ampm: String, val day: String, val mon: String, val dom: Int,
        val dayIdx: Int, val hRad: Float, val mRad: Float, val sRad: Float,
        val hour24: Int, val secFloat: Float, val tempNum: String,
        val bat: Int, val hr: Int, val steps: Int, val kcal: Int,
        val sunrise: String, val sunset: String, val distKm: String
    )

    fun drawFace(
        ctx: Context,
        canvas: Canvas,
        face: WatchFace,
        state: LiveWatchState,
        cal: Calendar = Calendar.getInstance(),
        overridePhoto: Bitmap? = null
    ) {
        val sec = cal.get(Calendar.SECOND) + cal.get(Calendar.MILLISECOND) / 1000f
        val min = cal.get(Calendar.MINUTE) + sec / 60f
        val hour24 = cal.get(Calendar.HOUR_OF_DAY)
        val hour12 = (hour24 % 12) + min / 60f
        val dayIdx = cal.get(Calendar.DAY_OF_WEEK) - 1
        val days = arrayOf("SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT")
        val months = arrayOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
        val t = TimeSnap(
            hh = "%02d".format(hour24),
            mm = "%02d".format(cal.get(Calendar.MINUTE)),
            ss = "%02d".format(cal.get(Calendar.SECOND)),
            ampm = if (hour24 >= 12) "PM" else "AM",
            day = days[dayIdx],
            mon = months[cal.get(Calendar.MONTH)],
            dom = cal.get(Calendar.DAY_OF_MONTH),
            dayIdx = dayIdx,
            hRad = (hour12 / 12f) * (2f * PI.toFloat()),
            mRad = (min / 60f) * (2f * PI.toFloat()),
            sRad = (sec / 60f) * (2f * PI.toFloat()),
            hour24 = hour24,
            secFloat = sec,
            tempNum = if (state.tempUnit == "F") "${(state.tempC * 9 / 5) + 32}" else "${state.tempC}",
            bat = state.battery,
            hr = state.hr,
            steps = state.steps,
            kcal = state.kcal,
            sunrise = state.solar.sunrise,
            sunset = state.solar.sunset,
            distKm = "%.2f".format(state.steps * 0.00072f)
        )

        val clip = Path().apply { addCircle(180f, 180f, 180f, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clip)
        canvas.translate(180f, 180f)

        val cfg = face.customConfig
        val activeHdKey = cfg?.hdKey ?: face.hdKey
        val activeBgRes = cfg?.bgDrawableRes ?: face.bgDrawableRes
        val photo = overridePhoto ?: cfg?.photoUriString?.let { getUriBitmap(ctx, it) }

        // If this is one of the 13 HD watch faces (whether in Gallery OR being edited in Studio!),
        // render the EXACT SAME 1:1 HD layout so Gallery and Edit screen match pixel-for-pixel!
        if (activeHdKey != null && activeBgRes != null && photo == null) {
            drawHdFace(
                ctx, canvas, activeHdKey, activeBgRes, t, state,
                overrideFont = cfg?.overrideFontKey,
                overrideHand = cfg?.overrideHandStyle,
                overrideHandColor = cfg?.handColorHex,
                overrideSecColor = cfg?.secColorHex,
                edges = if (cfg != null && cfg.useEdges) cfg.edges else null
            )
            canvas.restore()
            return
        }

        if (cfg != null) {
            drawCustomDial(ctx, canvas, cfg, state, t, photo)
            canvas.restore()
            return
        }

        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val dateLabel = "${t.day} %02d".format(t.dom)

        when (face.renderer) {
            BuiltinRenderer.HD_IMAGE -> {
                if (activeBgRes != null && face.hdKey != null) {
                    drawHdFace(ctx, canvas, face.hdKey, activeBgRes, t, state, null, null, null, null, null)
                } else {
                    canvas.drawColor(0xFF0F172A.toInt())
                    txt(ctx, canvas, "${t.hh}:${t.mm}", 0f, -8f, face.fontKey, 54f, 0xFFF8FAFC.toInt())
                }
            }

            BuiltinRenderer.CREATIVE_TRAIN -> {
                // Bright daylight meadow & sky so railway track + 6-car train pop cleanly!
                p.shader = LinearGradient(
                    0f, -180f, 0f, 180f,
                    intArrayOf(0xFFBAE6FD.toInt(), 0xFFE0F2FE.toInt(), 0xFFBBF7D0.toInt(), 0xFF86EFAC.toInt()),
                    floatArrayOf(0f, 0.45f, 0.72f, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawRect(-180f, -180f, 180f, 180f, p); p.shader = null
                p.color = 0xFF86EFAC.toInt()
                val hill = Path().apply {
                    moveTo(-180f, 65f); quadTo(-65f, 15f, 45f, 62f)
                    quadTo(125f, 26f, 180f, 68f); lineTo(180f, 180f); lineTo(-180f, 180f); close()
                }
                canvas.drawPath(hill, p)
                p.color = 0xEEFFFFFF.toInt(); canvas.drawCircle(0f, 0f, 118f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = 0xFF94A3B8.toInt(); canvas.drawCircle(0f, 0f, 118f, p)
                p.strokeWidth = 28f; p.color = 0xFF64748B.toInt(); canvas.drawCircle(0f, 0f, 148f, p)
                p.strokeWidth = 3.2f; p.color = 0xFF78350F.toInt()
                for (i in 0 until 60) {
                    val a = (i / 60f) * 2f * PI.toFloat() - PI.toFloat() / 2f
                    canvas.drawLine(cos(a) * 135f, sin(a) * 135f, cos(a) * 161f, sin(a) * 161f, p)
                }
                p.strokeWidth = 2.4f; p.color = 0xFFE2E8F0.toInt()
                canvas.drawCircle(0f, 0f, 141f, p); canvas.drawCircle(0f, 0f, 155f, p)
                p.style = Paint.Style.FILL; p.color = 0xFFDC2626.toInt()
                canvas.drawRoundRect(RectF(-18f, -135f, 18f, -124f), 3f, 3f, p)
                drawTicks(canvas, 112f, 12, 0xFF334155.toInt(), 2f)
                txt(ctx, canvas, dateLabel, 0f, -52f, "dancing_script_700", 17f, 0xFF0369A1.toInt())
                txt(ctx, canvas, "${t.hh}:${t.mm}", 0f, -8f, "great_vibes_400", 52f, 0xFF0F172A.toInt())
                txt(ctx, canvas, "♥${t.hr} · ${t.steps} steps · ${t.bat}%", 0f, 44f, "dancing_script_700", 14f, 0xFF334155.toInt())
                txt(ctx, canvas, "↑${t.sunrise}  ↓${t.sunset}", 0f, 68f, "dancing_script_700", 13f, 0xFF92400E.toInt())
                drawHand(canvas, t.hRad, 52f, 6.5f, 0xFF0F172A.toInt(), 10f, HandStyle.SWORD)
                drawHand(canvas, t.mRad, 78f, 4.5f, 0xFF1E3A8A.toInt(), 14f, HandStyle.SWORD)
                drawPivot(canvas, 0xFFDC2626.toInt())
                if (state.showSecondHand) {
                    val carColors = intArrayOf(
                        0xFFDC2626.toInt(), 0xFF2563EB.toInt(), 0xFF059669.toInt(),
                        0xFFD97706.toInt(), 0xFF7C3AED.toInt(), 0xFF0891B2.toInt(), 0xFFE11D48.toInt()
                    )
                    val baseAngle = t.sRad - PI.toFloat() / 2f
                    for (idx in carColors.indices.reversed()) {
                        val a = baseAngle - idx * 0.088f
                        canvas.save()
                        canvas.rotate(Math.toDegrees(a.toDouble()).toFloat() + 90f)
                        canvas.translate(0f, -148f)
                        p.style = Paint.Style.FILL; p.color = carColors[idx]
                        val hw = if (idx == 0) 9.5f else 8f
                        canvas.drawRoundRect(RectF(-hw, -6f, hw, 6f), 2.5f, 2.5f, p)
                        p.color = 0xFFFEF08A.toInt()
                        if (idx == 0) {
                            canvas.drawCircle(hw - 2f, 0f, 2f, p)
                            p.color = 0xFF1E293B.toInt(); canvas.drawCircle(-2f, 0f, 2.6f, p)
                        } else {
                            canvas.drawRect(-4.5f, -2.5f, -1f, 2.5f, p)
                            canvas.drawRect(1f, -2.5f, 4.5f, 2.5f, p)
                        }
                        canvas.restore()
                    }
                }
            }

            BuiltinRenderer.LIGHT_IVORY -> {
                p.shader = RadialGradient(
                    0f, -20f, 180f,
                    intArrayOf(0xFFFFFDF7.toInt(), 0xFFF3EAD8.toInt(), 0xFFDFD0B3.toInt()),
                    floatArrayOf(0f, 0.7f, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawRect(-180f, -180f, 180f, 180f, p); p.shader = null
                drawTicks(canvas, 166f, 60, 0xFF1E3A8A.toInt(), 2.2f)
                arrayOf("XII", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI").forEachIndexed { i, lbl ->
                    val a = (i / 12f) * 2f * PI.toFloat() - PI.toFloat() / 2f
                    txt(ctx, canvas, lbl, cos(a) * 136f, sin(a) * 136f, "playfair_display_700", 20f, 0xFF1E3A8A.toInt())
                }
                txt(ctx, canvas, "Heritage", 0f, -74f, "great_vibes_400", 30f, 0xFF1E3A8A.toInt())
                txt(ctx, canvas, dateLabel, 0f, 46f, "playfair_display_700", 12f, 0xFF475569.toInt())
                drawPercentBadge(ctx, canvas, 0f, 74f, t.bat, isLight = true, accent = 0xFF1D4ED8.toInt())
                drawHand(canvas, t.hRad, 84f, 10f, 0xFF1E3A8A.toInt(), 16f, HandStyle.SWORD)
                drawHand(canvas, t.mRad, 122f, 7f, 0xFF1D4ED8.toInt(), 20f, HandStyle.SWORD)
                if (state.showSecondHand) drawSecHand(canvas, t.sRad, 138f, 0xFFB45309.toInt())
                drawPivot(canvas, 0xFFB45309.toInt())
            }

            BuiltinRenderer.LIGHT_AZURE -> {
                p.shader = LinearGradient(
                    0f, -180f, 0f, 180f,
                    intArrayOf(0xFFE0F2FE.toInt(), 0xFFF8FAFC.toInt(), 0xFFDBEAFE.toInt()),
                    floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawRect(-180f, -180f, 180f, 180f, p); p.shader = null
                drawTicks(canvas, 166f, 60, 0xFF0369A1.toInt(), 2.1f)
                txt(ctx, canvas, "$dateLabel · ${state.tempDisplay}", 0f, -104f, "rajdhani_700", 13f, 0xFF0369A1.toInt())
                txt(ctx, canvas, "${t.hh}:${t.mm}", 0f, -64f, "playfair_display_700", 44f, 0xFF0F172A.toInt())
                drawSpeedometerGauge(ctx, canvas, -64f, 58f, 36f, t.bat / 100f, "${t.bat}%", isLight = true, baseCol = 0xFFCBD5E1.toInt(), progCol = 0xFF16A34A.toInt())
                drawSpeedometerGauge(ctx, canvas, 64f, 58f, 36f, ((t.hr - 40f) / 130f).coerceIn(0f, 1f), "${t.hr}", isLight = true, baseCol = 0xFFCBD5E1.toInt(), progCol = 0xFFE11D48.toInt())
                txt(ctx, canvas, "BAT", -64f, 106f, "orbitron_700", 10f, 0xFF475569.toInt())
                txt(ctx, canvas, "HR", 64f, 106f, "orbitron_700", 10f, 0xFF475569.toInt())
                drawHand(canvas, t.hRad, 78f, 9f, 0xFF0F172A.toInt(), 12f, HandStyle.BATON)
                drawHand(canvas, t.mRad, 116f, 6.5f, 0xFF0369A1.toInt(), 16f, HandStyle.BATON)
                if (state.showSecondHand) drawSecHand(canvas, t.sRad, 134f, 0xFFE11D48.toInt())
                drawPivot(canvas, 0xFF0369A1.toInt())
            }

            BuiltinRenderer.SPORT_MINT -> {
                p.shader = RadialGradient(
                    0f, -10f, 180f,
                    intArrayOf(0xFFFFFFFF.toInt(), 0xFFECFDF5.toInt(), 0xFFA7F3D0.toInt()),
                    floatArrayOf(0f, 0.72f, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawRect(-180f, -180f, 180f, 180f, p); p.shader = null
                p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = 10f
                val stepPct = (t.steps.toFloat() / maxOf(1, state.stepTarget)).coerceIn(0f, 1f)
                p.color = 0xFFD1FAE5.toInt(); canvas.drawArc(RectF(-156f, -156f, 156f, 156f), 200f, 140f, false, p)
                p.color = 0xFF059669.toInt(); canvas.drawArc(RectF(-156f, -156f, 156f, 156f), 200f, 140f * stepPct, false, p)
                p.color = 0xFFBFDBFE.toInt(); canvas.drawArc(RectF(-156f, -156f, 156f, 156f), 20f, 140f, false, p)
                p.color = 0xFF0284C7.toInt(); canvas.drawArc(RectF(-156f, -156f, 156f, 156f), 20f, 140f * (t.bat / 100f), false, p)
                txt(ctx, canvas, "$dateLabel · ${state.tempDisplay}", 0f, -66f, "rajdhani_700", 15f, 0xFF065F46.toInt())
                txt(ctx, canvas, "${t.hh}:${t.mm}", 0f, -10f, "oxanium_800", 62f, 0xFF064E3B.toInt())
                drawPercentBadge(ctx, canvas, -48f, 52f, t.bat, isLight = true, accent = 0xFF0284C7.toInt())
                txt(ctx, canvas, "♥${t.hr} · ${t.steps}", 44f, 52f, "rajdhani_700", 16f, 0xFF064E3B.toInt())
                txt(ctx, canvas, "${t.kcal} KCAL · ↑${t.sunrise}", 0f, 92f, "share_tech_mono_400", 12f, 0xFF047857.toInt())
            }

            BuiltinRenderer.SCENE_COTTAGE -> {
                val isNight = t.hour24 < 6 || t.hour24 >= 19
                val isDusk = t.hour24 in 17..18 || t.hour24 in 6..7
                val topCol = if (isNight) 0xFF0B132B.toInt() else if (isDusk) 0xFFEA580C.toInt() else 0xFF0284C7.toInt()
                val botCol = if (isNight) 0xFF1D3557.toInt() else if (isDusk) 0xFFFDE68A.toInt() else 0xFFBAE6FD.toInt()
                p.shader = LinearGradient(0f, -180f, 0f, 80f, topCol, botCol, Shader.TileMode.CLAMP)
                canvas.drawRect(-180f, -180f, 180f, 180f, p); p.shader = null
                if (isNight) {
                    p.color = 0xFFFFFFFF.toInt()
                    listOf(-110 to -90, -70 to -130, 80 to -115, 118 to -68, -135 to -35, 30 to -142).forEach { (sx, sy) ->
                        canvas.drawCircle(sx.toFloat(), sy.toFloat(), 2f, p)
                    }
                }
                val ca = (if (isNight) 0.75f else ((t.hour24 - 6f) / 12f).coerceIn(0.12f, 0.88f)) * PI.toFloat()
                val sx = -cos(ca) * 112f; val sy = -18f - sin(ca) * 86f
                p.color = if (isNight) 0x33E2E8F0 else 0x55FDE047
                canvas.drawCircle(sx, sy, if (isNight) 26f else 34f, p)
                p.color = if (isNight) 0xFFF1F5F9.toInt() else 0xFFFDE047.toInt()
                canvas.drawCircle(sx, sy, if (isNight) 15f else 20f, p)
                // Layered hills
                p.color = if (isNight) 0xFF134E4A.toInt() else 0xFF22C55E.toInt()
                canvas.drawOval(RectF(-220f, 40f, 140f, 210f), p)
                p.color = if (isNight) 0xFF0F2922.toInt() else 0xFF15803D.toInt()
                canvas.drawOval(RectF(-160f, 52f, 230f, 230f), p)
                // Cottage + chimney + warm lit windows + door + path
                p.color = 0xFF78350F.toInt(); canvas.drawRect(14f, -6f, 26f, 18f, p)
                p.color = if (isNight) 0xFFCBD5E1.toInt() else 0xFFF8FAFC.toInt()
                canvas.drawRect(-32f, 22f, 32f, 74f, p)
                val roof = Path().apply { moveTo(-42f, 24f); lineTo(0f, -12f); lineTo(42f, 24f); close() }
                p.color = 0xFFB91C1C.toInt(); canvas.drawPath(roof, p)
                p.color = 0xFF78350F.toInt(); canvas.drawRoundRect(RectF(-8f, 46f, 8f, 74f), 4f, 4f, p)
                p.color = if (isNight || isDusk) 0xFFFDE047.toInt() else 0xFF0EA5E9.toInt()
                canvas.drawRect(-24f, 34f, -10f, 48f, p); canvas.drawRect(10f, 34f, 24f, 48f, p)
                // Crisp readout placed cleanly above celestial path
                txt(ctx, canvas, "$dateLabel · ${state.tempDisplay}", 0f, -110f, "rajdhani_700", 14f, 0xFFFFFFFF.toInt(), shadowCol = 0xAA000000.toInt())
                txt(ctx, canvas, "${t.hh}:${t.mm}", 0f, -66f, "oxanium_800", 54f, 0xFFFFFFFF.toInt(), shadowCol = 0xAA000000.toInt())
                txt(ctx, canvas, "↑${t.sunrise}  ↓${t.sunset} · BAT ${t.bat}%", 0f, 112f, "share_tech_mono_400", 11.5f, 0xFFF8FAFC.toInt(), shadowCol = 0xAA000000.toInt())
            }

            BuiltinRenderer.FESTIVAL_LANTERN -> {
                p.shader = RadialGradient(0f, 0f, 180f, 0xFF7C2D12.toInt(), 0xFF1C0A00.toInt(), Shader.TileMode.CLAMP)
                canvas.drawRect(-180f, -180f, 180f, 180f, p); p.shader = null
                for (i in 0 until 12) {
                    val a = (i / 12f) * 2f * PI.toFloat() + t.secFloat * 0.03f
                    val lx = cos(a) * 124f; val ly = sin(a) * 124f
                    p.color = 0x66F59E0B; canvas.drawCircle(lx, ly, 16f, p)
                    p.color = 0xFFFDE047.toInt(); canvas.drawCircle(lx, ly, 6f, p)
                }
                txt(ctx, canvas, "${t.hh}:${t.mm}", 0f, -8f, "playfair_display_700", 56f, 0xFFFEF08A.toInt())
                txt(ctx, canvas, "$dateLabel · BAT ${t.bat}%", 0f, 44f, "rajdhani_700", 15f, 0xFFFDBA74.toInt())
            }

            BuiltinRenderer.RETRO_ARCADE -> {
                canvas.drawColor(0xFF090418.toInt())
                p.style = Paint.Style.STROKE; p.strokeWidth = 3f
                p.color = 0xFFEC4899.toInt(); canvas.drawCircle(0f, 0f, 160f, p)
                p.color = 0xFF22D3EE.toInt(); canvas.drawCircle(0f, 0f, 148f, p)
                txt(ctx, canvas, "SCORE ${t.steps}", 0f, -72f, "bungee_400", 15f, 0xFFFDE047.toInt())
                txt(ctx, canvas, "${t.hh}:${t.mm}", 0f, -4f, "bungee_400", 54f, 0xFF22D3EE.toInt())
                txt(ctx, canvas, "HP ${t.bat}%  ♥${t.hr}", 0f, 58f, "bungee_400", 14f, 0xFFEC4899.toInt())
                txt(ctx, canvas, dateLabel, 0f, 92f, "share_tech_mono_400", 13f, 0xFFA5B4FC.toInt())
            }

            BuiltinRenderer.HERO_SHIELD -> {
                p.style = Paint.Style.FILL
                p.color = 0xFFDC2626.toInt(); canvas.drawCircle(0f, 0f, 180f, p)
                p.color = 0xFFE2E8F0.toInt(); canvas.drawCircle(0f, 0f, 142f, p)
                p.color = 0xFFDC2626.toInt(); canvas.drawCircle(0f, 0f, 108f, p)
                p.color = 0xFF1D4ED8.toInt(); canvas.drawCircle(0f, 0f, 76f, p)
                txt(ctx, canvas, "★", 0f, -4f, "orbitron_900", 72f, 0xFFFFFFFF.toInt())
                txt(ctx, canvas, "${t.hh}:${t.mm}", 0f, -118f, "orbitron_900", 24f, 0xFFFFFFFF.toInt())
                txt(ctx, canvas, "♥${t.hr} · ${t.bat}%", 0f, 120f, "rajdhani_700", 15f, 0xFFFFFFFF.toInt())
                drawHand(canvas, t.hRad, 80f, 10f, 0xFFFFFFFF.toInt(), 14f, HandStyle.SWORD)
                drawHand(canvas, t.mRad, 118f, 7f, 0xFFFFFFFF.toInt(), 18f, HandStyle.SWORD)
                if (state.showSecondHand) drawSecHand(canvas, t.sRad, 138f, 0xFFFDE047.toInt())
                drawPivot(canvas, 0xFF0F172A.toInt())
            }

            BuiltinRenderer.SPACE_ORBIT -> {
                p.shader = RadialGradient(0f, 0f, 180f, 0xFF0F2A4A.toInt(), 0xFF020617.toInt(), Shader.TileMode.CLAMP)
                canvas.drawRect(-180f, -180f, 180f, 180f, p); p.shader = null
                p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = 0xFF38BDF8.toInt()
                canvas.save(); canvas.rotate(-18f); canvas.drawOval(RectF(-150f, -46f, 150f, 46f), p); canvas.restore()
                txt(ctx, canvas, dateLabel, 0f, -72f, "audiowide_400", 14f, 0xFF7DD3FC.toInt())
                txt(ctx, canvas, "${t.hh}:${t.mm}", 0f, -8f, "audiowide_400", 54f, 0xFFFFFFFF.toInt())
                txt(ctx, canvas, "BAT ${t.bat}% · ↑${t.sunrise}", 0f, 72f, "share_tech_mono_400", 12f, 0xFF38BDF8.toInt())
            }

            BuiltinRenderer.CUSTOM -> Unit
        }
        canvas.restore()
    }

    /** Exact 1:1 port of ALL 13 HD watch faces from sk55_app_preview.html v9! */
    private fun drawHdFace(
        ctx: Context,
        canvas: Canvas,
        hdKey: String,
        bgRes: Int,
        t: TimeSnap,
        state: LiveWatchState,
        overrideFont: String?,
        overrideHand: HandStyle?,
        overrideHandColor: Int?,
        overrideSecColor: Int?,
        edges: EdgeSlots?
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        getBgBitmap(ctx, bgRes)?.let { canvas.drawBitmap(it, null, RectF(-180f, -180f, 180f, 180f), p) }
            ?: canvas.drawColor(0xFF0F172A.toInt())

        val wdArr = arrayOf("SU", "MO", "TU", "WE", "TH", "FR", "SA")
        val batPct = (t.bat / 100f).coerceIn(0f, 1f)
        val stepPct = (t.steps / 10000f).coerceIn(0f, 1f)
        val hrPct = ((t.hr - 40f) / 130f).coerceIn(0f, 1f)
        fun f(default: String) = overrideFont ?: default
        fun hs(default: HandStyle) = overrideHand ?: default

        when (hdKey) {
            "titanium_mech" -> {
                wdArr.forEachIndexed { i, wd ->
                    val a = (i / 7f) * 2f * PI.toFloat() - PI.toFloat() / 2f
                    txt(ctx, canvas, wd, cos(a) * 40f, -90f + sin(a) * 40f, "orbitron_700", 10f, if (i == t.dayIdx) 0xFFFFFFFF.toInt() else 0xFFCBD5E1.toInt())
                }
                txt(ctx, canvas, "${t.dom}", 0f, -90f, "michroma_400", 23f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "${t.hr}", -124f, -40f, "oxanium_700", 19f, 0xFF0F172A.toInt())
                txt(ctx, canvas, "${t.steps}", 114f, -40f, "oxanium_700", 19f, 0xFF0F172A.toInt())
                txt(ctx, canvas, t.sunset, -112f, 42f, "oxanium_700", 18f, 0xFF0F172A.toInt())
                txt(ctx, canvas, t.sunrise, 108f, 42f, "oxanium_700", 18f, 0xFF0F172A.toInt())
                // Mask baked bar & draw dynamic 9-bar slanted lime GOAL progress bar
                p.style = Paint.Style.FILL; p.color = 0xFF0A0D12.toInt()
                canvas.drawRoundRect(RectF(45f, -14f, 149f, 12f), 4f, 4f, p)
                drawSegmentedLinear(canvas, 50f, -9f, 92f, 16f, 9, stepPct, 0xFF365314.toInt(), 0xFFA3E635.toInt(), slant = 5f)
                // Left recessed DSEG7 LCD bay!
                txt(ctx, canvas, "88:88", -97f, 2f, f("dseg7_bold"), 20f, 0x2294A3B8)
                txt(ctx, canvas, "${t.hh}:${t.mm}", -97f, 2f, f("dseg7_bold"), 20f, 0xFFF8FAFC.toInt(), shadowCol = 0x44FFFFFF)
                // Bottom analog battery dial + white needle
                val ba = Math.toRadians(145.0 + batPct * 250.0).toFloat()
                drawSubNeedle(canvas, 0f, 92f, ba, 28f, 3.8f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "${t.bat}", 0f, 121f, "michroma_400", 18f, 0xFFF8FAFC.toInt())
                drawHdHand(canvas, t.hRad, 94f, 15f, hs(HandStyle.TITANIUM), overrideHandColor)
                drawHdHand(canvas, t.mRad, 144f, 11f, hs(HandStyle.TITANIUM), overrideHandColor)
                if (state.showSecondHand) drawHdSec(canvas, t.sRad, 158f, overrideSecColor ?: 0xFFEF4444.toInt())
            }

            "cyan_tactical" -> {
                txt(ctx, canvas, "${t.hh}:${t.mm}", -6f, -112f, f("chakra_petch_700"), 38f, 0xFF020617.toInt())
                txt(ctx, canvas, t.ss, 59f, -107f, "chakra_petch_700", 20f, 0xFF1E293B.toInt())
                txt(ctx, canvas, t.day, -98f, -22f, "teko_700", 20f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "${t.dom}", -98f, 4f, "teko_700", 30f, 0xFFF8FAFC.toInt())
                val sa = Math.toRadians(150.0 + stepPct * 240.0).toFloat()
                drawSubNeedle(canvas, 102f, -32f, sa, 34f, 3.6f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "${t.steps}", 102f, 0f, "teko_700", 23f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "STEPS", 102f, 17f, "orbitron_700", 10f, 0xFFCBD5E1.toInt())
                p.style = Paint.Style.FILL; p.color = 0xFF06090E.toInt()
                canvas.drawRoundRect(RectF(-14f, 42f, 14f, 116f), 4f, 4f, p)
                drawSegmentedVertical(
                    canvas, -10f, 48f, 20f, 63f, 5, batPct, 0xFF1E293B.toInt(),
                    0xFF22C55E.toInt(),
                    palette = intArrayOf(0xFFEF4444.toInt(), 0xFFFB923C.toInt(), 0xFFFACC15.toInt(), 0xFF84CC16.toInt(), 0xFF22C55E.toInt())
                )
                txt(ctx, canvas, t.sunrise, -70f, 62f, "teko_700", 23f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, t.sunset, 68f, 62f, "teko_700", 23f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, t.tempNum, -68f, 104f, "teko_700", 26f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "${t.hr}", 60f, 104f, "teko_700", 26f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "${t.bat}", 0f, 128f, "teko_700", 18f, 0xFFF8FAFC.toInt())
                drawHdHand(canvas, t.hRad, 92f, 15f, hs(HandStyle.PERFORATED), overrideHandColor)
                drawHdHand(canvas, t.mRad, 144f, 12f, hs(HandStyle.PERFORATED), overrideHandColor)
                if (state.showSecondHand) drawHdSec(canvas, t.sRad, 158f, overrideSecColor ?: 0xFFEF4444.toInt())
            }

            "amber_turbine" -> {
                txt(ctx, canvas, "${t.hh}:${t.mm}", 0f, -96f, f("chakra_petch_700"), 34f, 0xFFF59E0B.toInt(), shadowCol = 0xAAF97316.toInt())
                txt(ctx, canvas, "${t.tempNum}°${state.tempUnit}", 22f, -48f, "chakra_petch_700", 17f, 0xFFF8FAFC.toInt())
                drawSubNeedle(canvas, -84f, 8f, Math.toRadians(140.0 + stepPct * 260.0).toFloat(), 28f, 3.6f, 0xFFF59E0B.toInt())
                txt(ctx, canvas, "${t.steps}", -84f, 34f, "chakra_petch_700", 18f, 0xFFF8FAFC.toInt())
                drawSubNeedle(canvas, 84f, 8f, Math.toRadians(140.0 + hrPct * 260.0).toFloat(), 28f, 3.6f, 0xFFF59E0B.toInt())
                txt(ctx, canvas, "${t.hr}", 84f, 34f, "chakra_petch_700", 18f, 0xFFF8FAFC.toInt())
                drawSubNeedle(canvas, 0f, 86f, Math.toRadians(140.0 + batPct * 260.0).toFloat(), 28f, 3.6f, 0xFFF59E0B.toInt())
                txt(ctx, canvas, "${t.bat}", 0f, 114f, "chakra_petch_700", 18f, 0xFFF8FAFC.toInt())
                canvas.save(); canvas.translate(82f, 86f); canvas.rotate(-39f)
                txt(ctx, canvas, "${t.dom}", 0f, 1f, "chakra_petch_700", 20f, 0xFFF8FAFC.toInt())
                canvas.restore()
                drawHdHand(canvas, t.hRad, 94f, 15f, hs(HandStyle.AMBER_ARROW), overrideHandColor)
                drawHdHand(canvas, t.mRad, 144f, 12f, hs(HandStyle.AMBER_ARROW), overrideHandColor)
                if (state.showSecondHand) drawHdSec(canvas, t.sRad, 156f, overrideSecColor ?: 0xFFF59E0B.toInt())
            }

            "carbon_matrix" -> {
                txt(ctx, canvas, "WEEK/Y 26", 24f, -124f, "michroma_400", 11f, 0xFFCBD5E1.toInt())
                txt(ctx, canvas, t.tempNum, 68f, -100f, "dseg7_bold_it", 21f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "88:88", 74f, -46f, f("dseg7_bold_it"), 32f, 0x2294A3B8)
                txt(ctx, canvas, "${t.hh}:${t.mm}", 74f, -46f, f("dseg7_bold_it"), 32f, 0xFFF8FAFC.toInt(), shadowCol = 0x44FFFFFF)
                txt(ctx, canvas, "${t.steps}", 80f, 2f, "dseg7_bold_it", 18f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, t.sunset, 80f, 34f, "dseg7_bold_it", 17f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "LON", -12f, 65f, "michroma_400", 11f, 0xFFCBD5E1.toInt())
                txt(ctx, canvas, "9:00", 60f, 65f, "dseg7_bold_it", 18f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, t.distKm, 68f, 96f, "dseg7_bold_it", 18f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "${t.dom}", -54f, -78f, "dseg7_bold", 22f, 0xFFF8FAFC.toInt())
                wdArr.forEachIndexed { i, wd ->
                    val a = (i / 7f) * 2f * PI.toFloat() - PI.toFloat() / 2f + 0.35f
                    txt(ctx, canvas, wd, -54f + cos(a) * 40f, -78f + sin(a) * 40f, "michroma_400", 8.5f, if (i == t.dayIdx) 0xFFFFFFFF.toInt() else 0xFFCBD5E1.toInt())
                }
                txt(ctx, canvas, "${t.hr}", -74f, 88f, "dseg7_bold_it", 18f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "BPM", -74f, 108f, "michroma_400", 8.5f, 0xFFCBD5E1.toInt())
                p.style = Paint.Style.STROKE; p.strokeWidth = 14f; p.color = 0xFF0A0D12.toInt()
                canvas.drawArc(RectF(-148f, -148f, 148f, 148f), 54f, 72f, false, p)
                drawSegArcAt(
                    canvas, 0f, 0f, 148f, 56f, 124f, 10, batPct, 0xFF1E293B.toInt(), 0xFF22C55E.toInt(), 7.5f,
                    palette = intArrayOf(0xFFEF4444.toInt(), 0xFFF97316.toInt(), 0xFFFACC15.toInt(), 0xFF84CC16.toInt(), 0xFF22C55E.toInt())
                )
                txt(ctx, canvas, "${t.bat}%", 6f, 128f, "dseg7_bold_it", 15f, 0xFFF8FAFC.toInt())
            }

            "camo_ranger" -> {
                txt(ctx, canvas, "${t.tempNum}°", -75f, -52f, "oxanium_700", 20f, 0xFFFFFFFF.toInt(), align = Paint.Align.RIGHT, shadowCol = 0xCC000000.toInt())
                txt(ctx, canvas, "${t.steps}", -75f, 0f, "oxanium_700", 20f, 0xFFFFFFFF.toInt(), align = Paint.Align.RIGHT, shadowCol = 0xCC000000.toInt())
                txt(ctx, canvas, "${t.kcal}", -75f, 55f, "oxanium_700", 20f, 0xFFFFFFFF.toInt(), align = Paint.Align.RIGHT, shadowCol = 0xCC000000.toInt())
                txt(ctx, canvas, t.hh, 72f, -40f, f("michroma_400"), 48f, 0xFFE8F5C8.toInt(), shadowCol = 0x99000000.toInt())
                txt(ctx, canvas, t.mm, 44f, 12f, f("michroma_400"), 36f, 0xFFE8F5C8.toInt(), shadowCol = 0x99000000.toInt())
                txt(ctx, canvas, t.ampm, 114f, 0f, "oxanium_700", 16f, 0xFFE8F5C8.toInt())
                txt(ctx, canvas, t.ss, 114f, 21f, "michroma_400", 21f, 0xFFE8F5C8.toInt())
                txt(ctx, canvas, t.day, 74f, 52f, "michroma_400", 18f, 0xFFE8F5C8.toInt())
                txt(ctx, canvas, "${t.mon} ${t.dom}", 74f, 71f, "oxanium_700", 14f, 0xFFD9F99D.toInt())
                txt(ctx, canvas, "${t.bat}", 0f, -108f, "oxanium_700", 19f, 0xFFFFFFFF.toInt())
                txt(ctx, canvas, "${t.bat}", 0f, 116f, "oxanium_700", 19f, 0xFFFFFFFF.toInt())
                drawHdHand(canvas, t.hRad, 94f, 14f, hs(HandStyle.CAMO_GREEN), overrideHandColor)
                drawHdHand(canvas, t.mRad, 140f, 11f, hs(HandStyle.CAMO_GREEN), overrideHandColor)
                if (state.showSecondHand) drawHdSec(canvas, t.sRad, 154f, overrideSecColor ?: 0xFF22C55E.toInt())
            }

            "tactical_camo" -> {
                txt(ctx, canvas, "ASIA/KOLKATA", 0f, -135f, "teko_700", 14f, 0xFFCBD5B8.toInt())
                txt(ctx, canvas, "LON", 0f, -76f, "teko_700", 22f, 0xFFE5E0C2.toInt())
                txt(ctx, canvas, "6:08", 0f, -56f, "teko_700", 18f, 0xFFB5C4A3.toInt())
                txt(ctx, canvas, "${t.bat}", -110f, -56f, "teko_700", 20f, 0xFFE8DFC0.toInt())
                txt(ctx, canvas, "100", 110f, -56f, "teko_700", 20f, 0xFFE8DFC0.toInt())
                p.style = Paint.Style.FILL
                for (i in 0 until 11) {
                    p.color = if (i < (batPct * 11).roundToInt()) 0xFFEEE4C4.toInt() else 0xFF2D3228.toInt()
                    val y = 60f - i * 10.2f; val w = 5.5f + i * 0.9f
                    canvas.drawRect(-151f, y, -151f + w, y + 7.2f, p)
                }
                for (i in 0 until 15) {
                    p.color = if (i < (stepPct * 15).roundToInt()) 0xFFEEE4C4.toInt() else 0xFF2D3228.toInt()
                    val y = 60f - i * 7.5f; val w = 5f + i * 0.65f
                    canvas.drawRect(151f - w, y, 151f, y + 5.2f, p)
                }
                txt(ctx, canvas, "88:88", 0f, -2f, f("dseg7_bold"), 48f, 0x22EEE4C4)
                txt(ctx, canvas, "${t.hh}:${t.mm}", 0f, -2f, f("dseg7_bold"), 48f, 0xFFF1E8CB.toInt())
                txt(ctx, canvas, t.ss, 117f, 16f, "teko_700", 24f, 0xFFF1E8CB.toInt())
                txt(ctx, canvas, "${t.ampm} W26", 0f, 44f, "teko_700", 15f, 0xFFA9B597.toInt())
                txt(ctx, canvas, "${t.mon} ${t.dom}", 0f, 68f, "teko_700", 25f, 0xFFF1E8CB.toInt())
                txt(ctx, canvas, t.day, 0f, 91f, "teko_700", 20f, 0xFFF1E8CB.toInt())
                txt(ctx, canvas, t.sunrise, -104f, 88f, "teko_700", 22f, 0xFFC8D4B8.toInt())
                txt(ctx, canvas, t.sunset, 102f, 88f, "teko_700", 22f, 0xFFC8D4B8.toInt())
                txt(ctx, canvas, "${t.steps}", 0f, 146f, "teko_700", 36f, 0xFF11140F.toInt())
            }

            "matrix_world" -> {
                drawSegArcAt(canvas, -71f, -90f, 44f, -225f, 45f, 22, batPct, 0xFF20262C.toInt(), 0xFFEA580C.toInt(), 5.5f)
                drawSegArcAt(canvas, -71f, -90f, 36f, -225f, 45f, 18, batPct, 0xFF1A1F24.toInt(), 0xFFF97316.toInt(), 4.5f)
                drawSegmentedLinear(canvas, -110f, 46f, 134f, 9f, 26, stepPct, 0xFF20262C.toInt(), 0xFFEA580C.toInt())
                txt(ctx, canvas, "${t.bat}", -71f, -90f, "dseg7_bold_it", 21f, 0xFFD2F5D2.toInt(), shadowCol = 0x664ADE80)
                txt(ctx, canvas, "LON", 14f, -82f, "rajdhani_700", 14f, 0xFFA7BFA7.toInt())
                txt(ctx, canvas, "8:09", 56f, -82f, "dseg7_bold_it", 19f, 0xFFC8ECC8.toInt())
                wdArr.forEachIndexed { i, wd ->
                    val act = i == t.dayIdx
                    txt(ctx, canvas, wd, -10f + i * 25.5f, -49f, "aldrich_400", 12f, if (act) 0xFFD2F5D2.toInt() else 0x66A3B8A3)
                }
                txt(ctx, canvas, "WEEK 25", -135f, -30f, "aldrich_400", 11f, 0xFFC8E6C8.toInt(), align = Paint.Align.LEFT)
                txt(ctx, canvas, t.ampm, -81f, -30f, "dseg14_bold", 14f, 0xFFC8E6C8.toInt())
                txt(ctx, canvas, "DAY", -135f, 29f, "aldrich_400", 11f, 0xFFC8E6C8.toInt(), align = Paint.Align.LEFT)
                txt(ctx, canvas, "88:88", 35f, 0f, f("dseg7_bold_it"), 48f, 0x2286EFAC)
                txt(ctx, canvas, "${t.hh}:${t.mm}", 35f, 0f, f("dseg7_bold_it"), 48f, 0xFFCCEBCC.toInt(), shadowCol = 0x8886EFAC.toInt())
                txt(ctx, canvas, "%02d-%s".format(t.dom, t.mon), 102f, 47f, "dseg7_bold_it", 15f, 0xFFC8ECC8.toInt())
                txt(ctx, canvas, "${t.steps}", -80f, 74f, "oxanium_700", 23f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, t.sunrise, 22f, 74f, "oxanium_700", 19f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "${t.hr}", -34f, 128f, "dseg7_bold_it", 24f, 0xFFC8ECC8.toInt())
                txt(ctx, canvas, t.sunset, 40f, 128f, "dseg7_bold_it", 22f, 0xFFC8ECC8.toInt())
            }

            "cyber_16seg" -> {
                drawSegArcAt(canvas, -40f, -32f, 102f, 178f, 272f, 10, batPct, 0xFF24292E.toInt(), 0xFFCBD5E1.toInt(), 11f)
                txt(ctx, canvas, "${t.bat}", -10f, -101f, "oxanium_700", 27f, 0xFFD4D8DE.toInt())
                txt(ctx, canvas, "${t.hr}", 90f, -83f, "oxanium_700", 30f, 0xFFE2E8F0.toInt())
                txt(ctx, canvas, "DD", -90f, -64f, "michroma_400", 12f, 0xFFE2E8F0.toInt())
                txt(ctx, canvas, "${t.dom}", -98f, -42f, "oxanium_700", 25f, 0xFFCBD5E1.toInt())
                txt(ctx, canvas, "88:88", -20f, 12f, f("dseg14_bold"), 58f, 0x22FFFFFF)
                txt(ctx, canvas, "${t.hh}:${t.mm}", -20f, 12f, f("dseg14_bold"), 58f, 0xFFF1F5F9.toInt(), scaleY = 1.12f)
                txt(ctx, canvas, t.ss, 106f, -10f, "oxanium_700", 24f, 0xFFE2E8F0.toInt())
                txt(ctx, canvas, "24", 108f, 17f, "michroma_400", 15f, 0xFFE2E8F0.toInt())
                txt(ctx, canvas, "${t.tempNum}°", -44f, 84f, "oxanium_700", 21f, 0xFFF1F5F9.toInt())
                txt(ctx, canvas, t.sunset, 58f, 84f, "oxanium_700", 19f, 0xFFF1F5F9.toInt())
                txt(ctx, canvas, "${t.steps}", 16f, 114f, "oxanium_700", 26f, 0xFFE2E8F0.toInt())
            }

            "aqua_split" -> {
                txt(ctx, canvas, "Week 25", 80f, -89f, "michroma_400", 12f, 0xFF0F172A.toInt())
                txt(ctx, canvas, t.hh, 80f, -32f, f("dseg14_bold"), 54f, 0xFF020617.toInt(), scaleY = 1.12f)
                txt(ctx, canvas, t.mm, 80f, 36f, f("dseg14_bold"), 54f, 0xFF020617.toInt(), scaleY = 1.12f)
                txt(ctx, canvas, t.ss, 78f, 84f, "dseg14_bold", 22f, 0xFF020617.toInt())
                txt(ctx, canvas, "78", -38f, -80f, "michroma_400", 17f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "N", -36f, 72f, "michroma_400", 20f, 0xFFCBD5E1.toInt())
                p.style = Paint.Style.FILL; p.color = 0xFF0A0D12.toInt()
                canvas.drawRoundRect(RectF(-171f, -22f, -149f, 52f), 3f, 3f, p)
                drawSegmentedVertical(
                    canvas, -169f, -18f, 17f, 66f, 5, batPct, 0xFF1E293B.toInt(), 0xFF5EEAD4.toInt(),
                    palette = intArrayOf(0xFFF43F5E.toInt(), 0xFF5EEAD4.toInt(), 0xFF5EEAD4.toInt(), 0xFF5EEAD4.toInt(), 0xFF5EEAD4.toInt())
                )
                txt(ctx, canvas, "${t.bat}", -135f, -60f, "michroma_400", 13f, 0xFFE2E8F0.toInt())
                txt(ctx, canvas, "${t.steps}", -75f, -20f, "michroma_400", 19f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, t.sunset, -75f, 16f, "michroma_400", 18f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "${t.hr}", -82f, 50f, "michroma_400", 19f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "${t.day} ${t.dom}", 0f, 146f, "michroma_400", 18f, 0xFF99F6E4.toInt())
            }

            "redline_stack" -> {
                txt(ctx, canvas, "${t.bat}", -56f, -92f, "saira_condensed_700", 20f, 0xFFF8FAFC.toInt(), skewX = -0.18f)
                drawTriPtr(canvas, -56f, -86f, 46f, -0.35f, 8f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "${t.hr}", -86f, -29f, "saira_condensed_700", 28f, 0xFFF8FAFC.toInt(), skewX = -0.18f)
                drawTriPtr(canvas, -90f, -29f, 44f, -2.45f, 8f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "AM", 10f, -76f, "teko_700", 20f, if (t.ampm == "AM") 0xFFE2E8F0.toInt() else 0xFF475569.toInt(), skewX = -0.18f)
                txt(ctx, canvas, "PM", 46f, -76f, "teko_700", 20f, if (t.ampm == "PM") 0xFFE2E8F0.toInt() else 0xFF475569.toInt(), skewX = -0.18f)
                txt(ctx, canvas, t.ss, 108f, -77f, "michroma_400", 24f, 0xFF7DD3FC.toInt(), skewX = -0.15f)
                txt(ctx, canvas, "${t.hh}:${t.mm}", 56f, -4f, f("saira_condensed_700"), 80f, 0xFFE9EDF2.toInt(), skewX = -0.17f, scaleX = 0.88f, scaleY = 1.2f)
                txt(ctx, canvas, "${t.steps}", -35f, 68f, "teko_700", 28f, 0xFFE2E8F0.toInt(), skewX = -0.16f)
                txt(ctx, canvas, t.sunset, 86f, 68f, "teko_700", 28f, 0xFFE2E8F0.toInt(), skewX = -0.16f)
                txt(ctx, canvas, "${t.day} ${t.dom}", 0f, 109f, "michroma_400", 19f, 0xFFA5F3FC.toInt())
                txt(ctx, canvas, t.mon, 0f, 146f, "rajdhani_700", 24f, 0xFF0F172A.toInt())
            }

            "silver_deck" -> {
                txt(ctx, canvas, "${t.mon}-%02d".format(t.dom), 0f, -135f, "orbitron_700", 22f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, t.day, 0f, -98f, "michroma_400", 17f, 0xFF99F6E4.toInt())
                txt(ctx, canvas, "${t.hh}:${t.mm}", 0f, -42f, f("orbitron_700"), 58f, 0xFF05070A.toInt(), scaleX = 1.05f)
                txt(ctx, canvas, "AM | PM | 24h", 0f, 10f, "michroma_400", 10.5f, 0xFF334155.toInt())
                drawSubNeedle(canvas, -104f, 42f, Math.toRadians(145.0 + batPct * 250.0).toFloat(), 32f, 3.8f, 0xFFEF4444.toInt())
                txt(ctx, canvas, "${t.bat}", -104f, 67f, "orbitron_700", 20f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "${t.steps}", 18f, 38f, "michroma_400", 22f, 0xFFF8FAFC.toInt())
                drawTriPtr(canvas, 106f, 42f, 34f, Math.toRadians(145.0 + hrPct * 250.0).toFloat(), 8f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "${t.hr}", 106f, 42f, "orbitron_700", 20f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, t.distKm, -52f, 112f, "orbitron_700", 18f, 0xFF0F172A.toInt())
                txt(ctx, canvas, t.sunset, 52f, 112f, "orbitron_700", 18f, 0xFF0F172A.toInt())
                txt(ctx, canvas, t.ss, 0f, 146f, "orbitron_700", 23f, 0xFF0F172A.toInt())
            }

            "chrono_curve" -> {
                txt(ctx, canvas, t.tempNum, 56f, -118f, "orbitron_700", 20f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "${t.steps}", 74f, -84f, "orbitron_700", 20f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "${t.hr}", 94f, -50f, "orbitron_700", 20f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, t.sunrise, 78f, -17f, "orbitron_700", 19f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "${t.mon} ${t.dom}", -106f, -14f, "michroma_400", 18f, 0xFF0F172A.toInt())
                txt(ctx, canvas, "${t.hh}:${t.mm}", -38f, 36f, f("oxanium_700"), 54f, 0xFF0A0D12.toInt())
                txt(ctx, canvas, t.ss, 80f, 26f, "oxanium_700", 25f, 0xFF0F172A.toInt())
                txt(ctx, canvas, "24H", -76f, 86f, "michroma_400", 15f, 0xFF0F172A.toInt())
                drawSegArcAt(canvas, 0f, 116f, 39f, 130f, 410f, 20, batPct, 0xFF272B30.toInt(), 0xFFE2E8F0.toInt(), 6f)
                drawSegArcAt(canvas, 0f, 0f, 136f, 12f, 76f, 12, stepPct, 0xFF52525B.toInt(), 0xFFF8FAFC.toInt(), 7f)
                txt(ctx, canvas, "${t.bat}", 0f, 114f, "oxanium_700", 26f, 0xFFF8FAFC.toInt())
                drawTriPtr(canvas, 0f, 114f, 34f, 0.72f, 8f, 0xFFEF4444.toInt())
            }

            "slate_instrument" -> {
                val ha = (-PI.toFloat() * 0.92f + hrPct * PI.toFloat() * 0.42f)
                drawSubNeedle(canvas, -64f, -76f, ha, 42f, 3.8f, 0xFFDC2626.toInt())
                txt(ctx, canvas, "${t.hr}", -98f, -76f, "teko_700", 24f, 0xFF0F172A.toInt())
                val ba = (-PI.toFloat() * 0.5f + batPct * PI.toFloat() * 0.42f)
                drawSubNeedle(canvas, 64f, -76f, ba, 42f, 3.8f, 0xFFDC2626.toInt())
                txt(ctx, canvas, "${t.bat}", 98f, -76f, "teko_700", 24f, 0xFF0F172A.toInt())
                txt(ctx, canvas, "%02d %s".format(t.dom, t.day), 2f, -96f, "teko_700", 24f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "${t.hh}:${t.mm}", -58f, 4f, f("teko_700"), 84f, 0xFFE2E8F0.toInt(), scaleX = 0.80f)
                txt(ctx, canvas, t.ampm, 24f, -18f, "teko_700", 20f, 0xFFCBD5E1.toInt())
                txt(ctx, canvas, t.ss, 24f, 18f, "teko_700", 25f, 0xFFCBD5E1.toInt())
                txt(ctx, canvas, "STEPS", 104f, -30f, "rajdhani_700", 12f, 0xFF94A3B8.toInt())
                txt(ctx, canvas, "${t.steps}", 104f, -10f, "teko_700", 24f, 0xFFF8FAFC.toInt())
                txt(ctx, canvas, "CALORIES", 104f, 14f, "rajdhani_700", 11f, 0xFF94A3B8.toInt())
                txt(ctx, canvas, "${t.kcal}", 104f, 34f, "teko_700", 24f, 0xFFF8FAFC.toInt())
                p.style = Paint.Style.FILL; p.color = 0xFF080A0E.toInt()
                canvas.drawRoundRect(RectF(-130f, 49f, -14f, 65f), 3f, 3f, p)
                drawSegmentedLinear(
                    canvas, -124f, 52f, 100f, 10f, 14, stepPct, 0xFF1E293B.toInt(), 0xFF22C55E.toInt(), slant = 3.5f,
                    palette = intArrayOf(0xFFEF4444.toInt(), 0xFFF97316.toInt(), 0xFFFACC15.toInt(), 0xFF84CC16.toInt(), 0xFF22C55E.toInt())
                )
            }
        }

        // Only draw 4-edge complications if explicitly enabled in Studio Edit!
        if (edges != null) {
            drawEdgeComplications(ctx, canvas, edges, state)
        }
    }

    private fun drawCustomDial(
        ctx: Context,
        canvas: Canvas,
        cfg: CustomDialConfig,
        state: LiveWatchState,
        t: TimeSnap,
        photo: Bitmap?
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val dateLabel = "${t.day} %02d".format(t.dom)
        p.shader = RadialGradient(
            0f, -20f, 180f, cfg.bgColorHex,
            if (cfg.isLight) 0xFFD1D5DB.toInt() else 0xFF020617.toInt(), Shader.TileMode.CLAMP
        )
        canvas.drawRect(-180f, -180f, 180f, 180f, p); p.shader = null

        if (photo != null) {
            canvas.drawBitmap(photo, null, RectF(-180f, -180f, 180f, 180f), p)
            p.color = Color.argb((cfg.dimAlpha * 255).toInt().coerceIn(0, 220), 0, 0, 0)
            canvas.drawRect(-180f, -180f, 180f, 180f, p)
        }

        val ink = if (cfg.isLight && photo == null) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt()
        when (cfg.scaleStyle) {
            ScaleStyle.BATON -> drawTicks(canvas, 166f, 60, ink, 2.6f)
            ScaleStyle.TACHY -> drawTicks(canvas, 166f, 60, cfg.accentColorHex, 2.0f)
            ScaleStyle.COMPASS -> {
                drawTicks(canvas, 166f, 60, ink, 1.8f)
                txt(ctx, canvas, "N", 0f, -138f, "orbitron_700", 14f, cfg.accentColorHex)
                txt(ctx, canvas, "S", 0f, 138f, "orbitron_700", 14f, cfg.accentColorHex)
                txt(ctx, canvas, "E", 138f, 0f, "orbitron_700", 14f, cfg.accentColorHex)
                txt(ctx, canvas, "W", -138f, 0f, "orbitron_700", 14f, cfg.accentColorHex)
            }
            ScaleStyle.ARABIC -> {
                txt(ctx, canvas, "12", 0f, -136f, "oxanium_800", 22f, ink)
                txt(ctx, canvas, "6", 0f, 136f, "oxanium_800", 22f, ink)
                txt(ctx, canvas, "3", 136f, 0f, "oxanium_800", 22f, ink)
                txt(ctx, canvas, "9", -136f, 0f, "oxanium_800", 22f, ink)
            }
            ScaleStyle.ROMAN -> {
                arrayOf("XII", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI").forEachIndexed { i, lbl ->
                    val a = (i / 12f) * 2f * PI.toFloat() - PI.toFloat() / 2f
                    txt(ctx, canvas, lbl, cos(a) * 142f, sin(a) * 142f, "playfair_display_700", 18f, ink)
                }
            }
            ScaleStyle.MINIMAL -> {
                p.style = Paint.Style.FILL; p.color = cfg.accentColorHex
                for (i in 0 until 12) {
                    val a = (i / 12f) * 2f * PI.toFloat() - PI.toFloat() / 2f
                    canvas.drawCircle(cos(a) * 160f, sin(a) * 160f, 3.2f, p)
                }
            }
            ScaleStyle.NONE -> Unit
        }

        val dedupedEdges = cfg.edges.deduped(excludeBattery = cfg.compType != BatteryCompType.NONE)
        if (cfg.useEdges) drawEdgeComplications(ctx, canvas, dedupedEdges, state)

        val dp = cfg.datePart
        txt(ctx, canvas, dateLabel, 0f, if (cfg.layout == DialLayout.HYBRID) -82f else -68f, dp.fontKey, dp.sizeSp.toFloat().coerceIn(9f, 20f), dp.colorHex, dp.bold, dp.italic)
        if (cfg.layout == DialLayout.DIGITAL || cfg.layout == DialLayout.HYBRID) {
            val tp = cfg.timePart
            val yy = if (cfg.layout == DialLayout.HYBRID) -44f else -8f
            val maxSz = if (cfg.layout == DialLayout.HYBRID) 46f else 66f
            txt(ctx, canvas, "${t.hh}:${t.mm}", 0f, yy, tp.fontKey, tp.sizeSp.toFloat().coerceIn(18f, maxSz), tp.colorHex, tp.bold, tp.italic)
        }

        when (cfg.compType) {
            BatteryCompType.BAR -> {
                when (cfg.barStyle) {
                    BarStyle.ARC -> drawSegArcAt(canvas, 0f, 0f, 134f, 150f, 390f, cfg.barCount, t.bat / 100f, cfg.barBaseColorHex, cfg.barProgColorHex, 8f)
                    BarStyle.VERTICAL -> drawSegmentedVertical(canvas, -110f, 44f, 16f, 92f, cfg.barCount, t.bat / 100f, cfg.barBaseColorHex, cfg.barProgColorHex)
                    BarStyle.SLANTED -> drawSegmentedLinear(canvas, -76f, 96f, 152f, 12f, cfg.barCount, t.bat / 100f, cfg.barBaseColorHex, cfg.barProgColorHex, slant = 5f)
                    BarStyle.LINEAR -> drawSegmentedLinear(canvas, -76f, 96f, 152f, 12f, cfg.barCount, t.bat / 100f, cfg.barBaseColorHex, cfg.barProgColorHex)
                }
                txt(ctx, canvas, "BAT ${t.bat}%", 0f, 122f, cfg.batPart.fontKey, cfg.batPart.sizeSp.toFloat().coerceIn(9f, 16f), cfg.barProgColorHex, cfg.batPart.bold, cfg.batPart.italic)
            }
            BatteryCompType.SPEEDO -> {
                drawSpeedometerGauge(ctx, canvas, 0f, 84f, 34f, t.bat / 100f, "${t.bat}%", isLight = cfg.isLight, baseCol = cfg.barBaseColorHex, progCol = cfg.barProgColorHex)
            }
            BatteryCompType.PERCENT -> {
                drawPercentBadge(ctx, canvas, 0f, 102f, t.bat, isLight = cfg.isLight, accent = cfg.barProgColorHex)
            }
            BatteryCompType.NONE -> Unit
        }

        if (cfg.layout != DialLayout.DIGITAL && cfg.handStyle != HandStyle.NONE) {
            val hd = setOf(HandStyle.TITANIUM, HandStyle.PERFORATED, HandStyle.AMBER_ARROW, HandStyle.CAMO_GREEN)
            if (cfg.handStyle in hd && cfg.handColorHex == null) {
                drawHdHand(canvas, t.hRad, 88f, 14f, cfg.handStyle, null)
                drawHdHand(canvas, t.mRad, 130f, 10f, cfg.handStyle, null)
                if (state.showSecondHand) drawHdSec(canvas, t.sRad, 146f, cfg.secColorHex ?: cfg.accentColorHex)
            } else {
                val hCol = cfg.handColorHex ?: ink
                val sCol = cfg.secColorHex ?: cfg.accentColorHex
                drawHand(canvas, t.hRad, 84f, 10.5f, hCol, 16f, cfg.handStyle)
                drawHand(canvas, t.mRad, 122f, 7.5f, hCol, 20f, cfg.handStyle)
                if (state.showSecondHand) drawSecHand(canvas, t.sRad, 138f, sCol)
                drawPivot(canvas, sCol)
            }
        }
    }

    /** Crisp bevelled HD skeleton hands matching the v9 HTML preview! */
    private fun drawHdHand(canvas: Canvas, angleRad: Float, len: Float, w: Float, style: HandStyle, tint: Int?) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.save()
        canvas.rotate(Math.toDegrees(angleRad.toDouble()).toFloat())
        p.setShadowLayer(5f, 0f, 2f, 0x99000000.toInt())
        val outerCol = tint ?: when (style) {
            HandStyle.CAMO_GREEN -> 0xFF65A30D.toInt()
            HandStyle.AMBER_ARROW -> 0xFFCBD5E1.toInt()
            else -> 0xFFE2E8F0.toInt()
        }
        val innerCol = when (style) {
            HandStyle.CAMO_GREEN -> 0xFF1A2E05.toInt()
            HandStyle.AMBER_ARROW -> 0xFF1E293B.toInt()
            else -> 0xFF0F172A.toInt()
        }
        val body = Path().apply {
            moveTo(0f, -len)
            lineTo(w * 0.56f, -len * 0.65f)
            lineTo(w * 0.42f, 16f)
            lineTo(-w * 0.42f, 16f)
            lineTo(-w * 0.56f, -len * 0.65f)
            close()
        }
        p.style = Paint.Style.FILL; p.color = outerCol; canvas.drawPath(body, p)
        p.clearShadowLayer()
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.1f; p.color = 0xAA000000.toInt(); canvas.drawPath(body, p)
        // Hollow skeleton cutout!
        val hole = Path().apply {
            moveTo(0f, -len * 0.72f)
            lineTo(w * 0.24f, -len * 0.52f)
            lineTo(w * 0.16f, -10f)
            lineTo(-w * 0.16f, -10f)
            lineTo(-w * 0.24f, -len * 0.52f)
            close()
        }
        p.style = Paint.Style.FILL; p.color = innerCol; canvas.drawPath(hole, p)
        // Luminous tip highlight
        p.color = if (style == HandStyle.CAMO_GREEN) 0xFFBEF264.toInt() else 0xFFFFFFFF.toInt()
        canvas.drawRect(-1.5f, -len * 0.92f, 1.5f, -len * 0.75f, p)
        canvas.restore()
    }

    private fun drawHdSec(canvas: Canvas, angleRad: Float, len: Float, color: Int) {
        canvas.save()
        canvas.rotate(Math.toDegrees(angleRad.toDouble()).toFloat())
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color; strokeWidth = 2.4f; strokeCap = Paint.Cap.ROUND
            setShadowLayer(4f, 0f, 1f, 0x88000000.toInt())
        }
        canvas.drawLine(0f, 24f, 0f, -len, p)
        p.clearShadowLayer()
        p.style = Paint.Style.FILL
        canvas.drawCircle(0f, -len * 0.76f, 3.8f, p)
        p.color = 0xFF0F172A.toInt(); canvas.drawCircle(0f, 0f, 7f, p)
        p.color = color; canvas.drawCircle(0f, 0f, 3.2f, p)
        canvas.restore()
    }

    private fun drawSubNeedle(canvas: Canvas, cx: Float, cy: Float, angleRad: Float, len: Float, w: Float, color: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        canvas.save(); canvas.translate(cx, cy); canvas.rotate(Math.toDegrees(angleRad.toDouble()).toFloat())
        val needle = Path().apply { moveTo(-5f, -w * 0.6f); lineTo(len, 0f); lineTo(-5f, w * 0.6f); close() }
        p.color = color; canvas.drawPath(needle, p)
        p.color = 0xFF0F172A.toInt(); canvas.drawCircle(0f, 0f, 4.2f, p)
        p.color = color; canvas.drawCircle(0f, 0f, 2.2f, p)
        canvas.restore()
    }

    private fun drawTriPtr(canvas: Canvas, cx: Float, cy: Float, r: Float, angleRad: Float, sz: Float, color: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; this.color = color }
        canvas.save(); canvas.translate(cx, cy); canvas.rotate(Math.toDegrees(angleRad.toDouble()).toFloat())
        val tri = Path().apply { moveTo(r, 0f); lineTo(r - sz, -sz * 0.6f); lineTo(r - sz, sz * 0.6f); close() }
        canvas.drawPath(tri, p)
        canvas.restore()
    }

    private fun drawEdgeComplications(ctx: Context, canvas: Canvas, edges: EdgeSlots, state: LiveWatchState) {
        val slots = listOf(
            Triple(edges.tl, 202f, 52f) to 0xFFFB7185.toInt(),
            Triple(edges.tr, 286f, 52f) to 0xFFF59E0B.toInt(),
            Triple(edges.br, 20f, 52f) to 0xFF38BDF8.toInt(),
            Triple(edges.bl, 108f, 52f) to 0xFF22C55E.toInt()
        )
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for ((triple, col) in slots) {
            val (comp, startDeg, sweepDeg) = triple
            if (comp == EdgeComp.NONE) continue
            val text = when (comp) {
                EdgeComp.HR -> "HR ${state.hr} BPM"
                EdgeComp.BATTERY -> "BAT ${state.battery}%"
                EdgeComp.STEPS -> "STP ${state.steps}"
                EdgeComp.KCAL -> "${state.kcal} KCAL"
                EdgeComp.WEATHER -> state.tempDisplay
                EdgeComp.SUN -> "SUN ${state.solar.sunset}"
                EdgeComp.NONE -> ""
            }
            val pct = when (comp) {
                EdgeComp.HR -> ((state.hr - 40f) / 130f).coerceIn(0.15f, 1f)
                EdgeComp.BATTERY -> (state.battery / 100f).coerceIn(0.05f, 1f)
                EdgeComp.STEPS -> (state.steps.toFloat() / maxOf(1, state.stepTarget)).coerceIn(0.08f, 1f)
                EdgeComp.KCAL -> (state.kcal / 650f).coerceIn(0.12f, 1f)
                else -> 0.7f
            }
            p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = 17f; p.color = 0xCC0F172A.toInt()
            canvas.drawArc(RectF(-166f, -166f, 166f, 166f), startDeg, sweepDeg, false, p)
            p.strokeWidth = 4f; p.color = col
            canvas.drawArc(RectF(-173f, -173f, 173f, 173f), startDeg + 4f, (sweepDeg - 8f) * pct, false, p)
            val midDeg = startDeg + sweepDeg / 2f
            val midRad = Math.toRadians(midDeg.toDouble()).toFloat()
            canvas.save()
            canvas.translate(cos(midRad) * 150f, sin(midRad) * 150f)
            canvas.rotate(if (midDeg in 0f..180f) midDeg - 90f else midDeg + 90f)
            txt(ctx, canvas, text, 0f, 0f, "share_tech_mono_400", 8.5f, 0xFFF8FAFC.toInt(), bold = true)
            canvas.restore()
        }
    }

    private fun drawSpeedometerGauge(
        ctx: Context, canvas: Canvas, cx: Float, cy: Float, r: Float, pct: Float,
        valueText: String, isLight: Boolean, baseCol: Int, progCol: Int
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.save(); canvas.translate(cx, cy)
        p.style = Paint.Style.FILL; p.color = if (isLight) 0xE6FFFFFF.toInt() else 0xDD0A0E16.toInt()
        canvas.drawCircle(0f, 0f, r + 8f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.6f; p.color = if (isLight) 0x330F172A else 0x40E2E8F0
        canvas.drawCircle(0f, 0f, r + 8f, p)
        val rect = RectF(-r, -r, r, r)
        val clamped = pct.coerceIn(0f, 1f)
        p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = 5.5f
        p.color = baseCol; canvas.drawArc(rect, 140f, 260f, false, p)
        p.color = progCol; canvas.drawArc(rect, 140f, 260f * clamped.coerceAtLeast(0.02f), false, p)
        p.strokeWidth = 1.2f; p.color = if (isLight) 0x880F172A.toInt() else 0x88FFFFFF.toInt()
        for (i in 0..8) {
            val a = Math.toRadians(140.0 + 260.0 * (i / 8.0)).toFloat()
            canvas.drawLine(cos(a) * (r - 8f), sin(a) * (r - 8f), cos(a) * (r - 3f), sin(a) * (r - 3f), p)
        }
        canvas.save(); canvas.rotate(140f + 260f * clamped)
        val needle = Path().apply { moveTo(-6f, -2.5f); lineTo(r - 5f, 0f); lineTo(-6f, 2.5f); close() }
        p.style = Paint.Style.FILL; p.color = 0xFFEF4444.toInt(); canvas.drawPath(needle, p)
        canvas.restore()
        p.color = if (isLight) 0xFF1E293B.toInt() else 0xFFF8FAFC.toInt(); canvas.drawCircle(0f, 0f, 4f, p)
        txt(ctx, canvas, valueText, 0f, r * 0.56f, "oxanium_700", 11f, if (isLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt())
        canvas.restore()
    }

    private fun drawPercentBadge(ctx: Context, canvas: Canvas, cx: Float, cy: Float, battery: Int, isLight: Boolean, accent: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = RectF(cx - 34f, cy - 12f, cx + 34f, cy + 12f)
        p.style = Paint.Style.FILL; p.color = if (isLight) 0x220F172A else 0x33FFFFFF
        canvas.drawRoundRect(rect, 12f, 12f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.4f; p.color = accent
        canvas.drawRoundRect(rect, 12f, 12f, p)
        canvas.drawRoundRect(RectF(cx - 24f, cy - 5f, cx - 12f, cy + 5f), 2f, 2f, p)
        p.style = Paint.Style.FILL; p.color = accent
        canvas.drawRect(cx - 22.5f, cy - 3.5f, cx - 22.5f + 9f * (battery / 100f).coerceIn(0.05f, 1f), cy + 3.5f, p)
        txt(ctx, canvas, "$battery%", cx + 10f, cy, "oxanium_700", 11f, if (isLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt())
    }

    private fun drawSegmentedLinear(
        canvas: Canvas, x: Float, y: Float, w: Float, h: Float, count: Int,
        pct: Float, baseCol: Int, progCol: Int, slant: Float = 0f, palette: IntArray? = null
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val gap = 2.6f
        val segW = (w - gap * (count - 1)) / count
        val lit = (pct * count).roundToInt().coerceIn(0, count)
        for (i in 0 until count) {
            val sx = x + i * (segW + gap)
            p.color = if (i < lit) (palette?.get(minOf(palette.lastIndex, i * palette.size / count)) ?: progCol) else baseCol
            val path = Path().apply {
                moveTo(sx + slant, y); lineTo(sx + segW + slant, y)
                lineTo(sx + segW, y + h); lineTo(sx, y + h); close()
            }
            canvas.drawPath(path, p)
        }
    }

    private fun drawSegmentedVertical(
        canvas: Canvas, x: Float, y: Float, w: Float, h: Float, count: Int,
        pct: Float, baseCol: Int, progCol: Int, palette: IntArray? = null
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val gap = 3f
        val segH = (h - gap * (count - 1)) / count
        val lit = (pct * count).roundToInt().coerceIn(0, count)
        for (i in 0 until count) {
            val sy = y + h - (i + 1) * segH - i * gap
            p.color = if (i < lit) (palette?.get(minOf(palette.lastIndex, i * palette.size / count)) ?: progCol) else baseCol
            canvas.drawRoundRect(RectF(x, sy, x + w, sy + segH), 2f, 2f, p)
        }
    }

    private fun drawSegArcAt(
        canvas: Canvas, cx: Float, cy: Float, r: Float, startDeg: Float, endDeg: Float,
        count: Int, pct: Float, baseCol: Int, progCol: Int, strokeW: Float, palette: IntArray? = null
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = strokeW; strokeCap = Paint.Cap.BUTT
        }
        val sweepTotal = endDeg - startDeg
        val gap = 2.4f
        val segSweep = (sweepTotal - gap * (count - 1)) / count
        val lit = (pct * count).roundToInt().coerceIn(0, count)
        val rect = RectF(cx - r, cy - r, cx + r, cy + r)
        for (i in 0 until count) {
            p.color = if (i < lit) (palette?.get(minOf(palette.lastIndex, i * palette.size / count)) ?: progCol) else baseCol
            canvas.drawArc(rect, startDeg + i * (segSweep + gap), segSweep, false, p)
        }
    }

    private fun drawTicks(canvas: Canvas, radius: Float, count: Int, color: Int, majorWidth: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeCap = Paint.Cap.ROUND }
        for (i in 0 until count) {
            val major = count == 12 || i % 5 == 0
            p.strokeWidth = if (major) majorWidth else 1f
            val inner = radius - if (major) 10f else 5f
            val a = (i.toFloat() / count) * 2f * PI.toFloat() - PI.toFloat() / 2f
            canvas.drawLine(cos(a) * inner, sin(a) * inner, cos(a) * radius, sin(a) * radius, p)
        }
    }

    private fun drawHand(canvas: Canvas, angleRad: Float, length: Float, width: Float, color: Int, tail: Float, style: HandStyle) {
        canvas.save(); canvas.rotate(Math.toDegrees(angleRad.toDouble()).toFloat())
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; setShadowLayer(4f, 0f, 2f, 0x66000000) }
        when (style) {
            HandStyle.SWORD, HandStyle.AMBER_ARROW -> {
                val path = Path().apply {
                    moveTo(0f, -length); lineTo(width / 2f, -length * 0.25f)
                    lineTo(width * 0.35f, tail); lineTo(-width * 0.35f, tail); lineTo(-width / 2f, -length * 0.25f); close()
                }
                p.style = Paint.Style.FILL; canvas.drawPath(path, p)
            }
            HandStyle.SKELETON, HandStyle.PERFORATED -> {
                p.style = Paint.Style.STROKE; p.strokeWidth = 2.6f
                canvas.drawRoundRect(RectF(-width / 2f, -length, width / 2f, tail), width / 2f, width / 2f, p)
            }
            HandStyle.CAMO_GREEN -> {
                p.style = Paint.Style.FILL; p.color = 0xFF84CC16.toInt()
                canvas.drawRoundRect(RectF(-width / 2f, -length, width / 2f, tail), width / 2f, width / 2f, p)
            }
            HandStyle.NONE -> Unit
            else -> {
                p.style = Paint.Style.FILL
                canvas.drawRoundRect(RectF(-width / 2f, -length, width / 2f, tail), width / 2f, width / 2f, p)
            }
        }
        canvas.restore()
    }

    private fun drawSecHand(canvas: Canvas, angleRad: Float, length: Float, color: Int) {
        canvas.save(); canvas.rotate(Math.toDegrees(angleRad.toDouble()).toFloat())
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeWidth = 2.2f; strokeCap = Paint.Cap.ROUND }
        canvas.drawLine(0f, 22f, 0f, -length, p)
        p.style = Paint.Style.FILL; canvas.drawCircle(0f, -length * 0.72f, 3.6f, p)
        canvas.restore()
    }

    private fun drawPivot(canvas: Canvas, accent: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        p.color = 0xFF0F172A.toInt(); canvas.drawCircle(0f, 0f, 6.5f, p)
        p.color = accent; canvas.drawCircle(0f, 0f, 3f, p)
    }

    private fun txt(
        ctx: Context, canvas: Canvas, text: String, cx: Float, cy: Float,
        fontKey: String, size: Float, color: Int, bold: Boolean = false, italic: Boolean = false,
        align: Paint.Align = Paint.Align.CENTER, skewX: Float = 0f, scaleX: Float = 1f, scaleY: Float = 1f,
        shadowCol: Int? = null
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.textSize = size
            this.textAlign = align
            this.typeface = getTypeface(ctx, fontKey, bold, italic)
            if (skewX != 0f) this.textSkewX = skewX
            if (shadowCol != null) setShadowLayer(4f, 0f, 1.5f, shadowCol)
        }
        val fm = p.fontMetrics
        val baseY = -(fm.ascent + fm.descent) / 2f
        if (scaleX != 1f || scaleY != 1f) {
            canvas.save()
            canvas.translate(cx, cy)
            canvas.scale(scaleX, scaleY)
            canvas.drawText(text, 0f, baseY, p)
            canvas.restore()
        } else {
            canvas.drawText(text, cx, cy + baseY, p)
        }
    }
}
