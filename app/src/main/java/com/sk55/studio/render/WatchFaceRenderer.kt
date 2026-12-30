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
 * High-quality 360×360 native Android Canvas renderer for Kalobee SK55 dials.
 * The exact same bitmap output feeds both the live Jetpack Compose UI and WotaEncoder.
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
        val hh = "%02d".format(hour24)
        val mm = "%02d".format(cal.get(Calendar.MINUTE))
        val dayName = arrayOf("SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT")[cal.get(Calendar.DAY_OF_WEEK) - 1]
        val dom = "%02d".format(cal.get(Calendar.DAY_OF_MONTH))
        val dateLabel = "$dayName $dom"

        val hRad = (hour12 / 12f) * (2f * PI.toFloat())
        val mRad = (min / 60f) * (2f * PI.toFloat())
        val sRad = (sec / 60f) * (2f * PI.toFloat())

        val clip = Path().apply { addCircle(180f, 180f, 180f, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clip)
        canvas.translate(180f, 180f)

        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        if (face.customConfig != null) {
            drawCustomDial(ctx, canvas, face.customConfig, state, hh, mm, dateLabel, hRad, mRad, sRad, overridePhoto)
            canvas.restore()
            return
        }

        when (face.renderer) {
            BuiltinRenderer.HD_IMAGE -> {
                val bg = face.bgDrawableRes?.let { getBgBitmap(ctx, it) }
                if (bg != null) {
                    canvas.drawBitmap(bg, null, RectF(-180f, -180f, 180f, 180f), p)
                } else {
                    canvas.drawColor(0xFF0F172A.toInt())
                }
                val ink = if (face.isLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt()
                // Crisp digital time band + metrics
                val timeY = if (face.handStyle == HandStyle.NONE) -14f else -54f
                val timeSize = if (face.handStyle == HandStyle.NONE) 56f else 36f
                drawText(ctx, canvas, "$hh:$mm", 0f, timeY, face.fontKey, timeSize, ink, bold = true)
                drawText(ctx, canvas, "$dateLabel · ${state.tempDisplay}", 0f, timeY - 38f, "rajdhani_700", 14f, face.accentColorHex, bold = true)
                if (face.handStyle == HandStyle.NONE) {
                    drawSegmentedLinear(canvas, -76f, 44f, 152f, 12f, 10, state.battery / 100f, 0xFF2B3440.toInt(), face.accentColorHex)
                    drawText(ctx, canvas, "BAT ${state.battery}%  ♥${state.hr}  ${state.steps}", 0f, 76f, "rajdhani_700", 14f, ink, bold = true)
                    drawText(ctx, canvas, "↑${state.solar.sunrise}  ↓${state.solar.sunset}", 0f, 104f, "share_tech_mono_400", 12f, face.accentColorHex)
                } else {
                    drawText(ctx, canvas, "♥${state.hr}   ${state.steps}   ${state.battery}%", 0f, 92f, "rajdhani_700", 14f, ink, bold = true)
                    drawHand(canvas, hRad, 78f, 10f, ink, 16f, face.handStyle)
                    drawHand(canvas, mRad, 118f, 7f, face.accentColorHex, 20f, face.handStyle)
                    if (state.showSecondHand) drawSecHand(canvas, sRad, 136f, 0xFFEF4444.toInt())
                    drawPivot(canvas, face.accentColorHex)
                }
            }

            BuiltinRenderer.CREATIVE_TRAIN -> {
                // Bright daylight sky & meadow so track and 6-car train pop clearly!
                val sky = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(0f, -180f, 0f, 180f,
                        intArrayOf(0xFFBAE6FD.toInt(), 0xFFE0F2FE.toInt(), 0xFFBBF7D0.toInt(), 0xFF86EFAC.toInt()),
                        floatArrayOf(0f, 0.45f, 0.72f, 1f), Shader.TileMode.CLAMP)
                }
                canvas.drawRect(-180f, -180f, 180f, 180f, sky)

                // Soft meadow rolling hills
                p.style = Paint.Style.FILL
                p.color = 0xFF86EFAC.toInt()
                val hill = Path().apply {
                    moveTo(-180f, 65f)
                    quadTo(-65f, 15f, 45f, 62f)
                    quadTo(125f, 26f, 180f, 68f)
                    lineTo(180f, 180f)
                    lineTo(-180f, 180f)
                    close()
                }
                canvas.drawPath(hill, p)

                // Crisp circular inner ivory-sky face card
                p.color = 0xEBFFFFFF.toInt()
                canvas.drawCircle(0f, 0f, 118f, p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2f
                p.color = 0xFF94A3B8.toInt()
                canvas.drawCircle(0f, 0f, 118f, p)

                // Clearly visible circular railway ballast, wooden sleepers & steel rails
                p.style = Paint.Style.STROKE
                p.strokeWidth = 28f
                p.color = 0xFF64748B.toInt()
                canvas.drawCircle(0f, 0f, 148f, p)

                // Sleepers
                p.strokeWidth = 3.2f
                p.color = 0xFF78350F.toInt()
                for (i in 0 until 60) {
                    val a = (i / 60f) * 2f * PI.toFloat() - PI.toFloat() / 2f
                    canvas.drawLine(cos(a) * 135f, sin(a) * 135f, cos(a) * 161f, sin(a) * 161f, p)
                }
                // Twin steel rails
                p.strokeWidth = 2.4f
                p.color = 0xFFE2E8F0.toInt()
                canvas.drawCircle(0f, 0f, 141f, p)
                canvas.drawCircle(0f, 0f, 155f, p)

                // Station roof marker at 12 o'clock
                p.style = Paint.Style.FILL
                p.color = 0xFFDC2626.toInt()
                canvas.drawRoundRect(RectF(-18f, -135f, 18f, -124f), 3f, 3f, p)

                // Tick marks inside dial
                drawTicks(canvas, 112f, 12, 0xFF334155.toInt(), 2f)

                // Classic Cursive Typography!
                drawText(ctx, canvas, dateLabel, 0f, -52f, "dancing_script_700", 17f, 0xFF0369A1.toInt())
                drawText(ctx, canvas, "$hh:$mm", 0f, -8f, "great_vibes_400", 52f, 0xFF0F172A.toInt())
                drawText(ctx, canvas, "♥${state.hr} · ${state.steps} steps · ${state.battery}%", 0f, 44f, "dancing_script_700", 14f, 0xFF334155.toInt())
                drawText(ctx, canvas, "↑${state.solar.sunrise}  ↓${state.solar.sunset}", 0f, 68f, "dancing_script_700", 13f, 0xFF92400E.toInt())

                // Analog hands subtle
                drawHand(canvas, hRad, 52f, 6.5f, 0xFF0F172A.toInt(), 10f, HandStyle.SWORD)
                drawHand(canvas, mRad, 78f, 4.5f, 0xFF1E3A8A.toInt(), 14f, HandStyle.SWORD)
                drawPivot(canvas, 0xFFDC2626.toInt())

                // Long 6-carriage train + red locomotive orbiting as second hand!
                if (state.showSecondHand) {
                    val carColors = intArrayOf(
                        0xFFDC2626.toInt(), // Loco
                        0xFF2563EB.toInt(), // Car 1
                        0xFF059669.toInt(), // Car 2
                        0xFFD97706.toInt(), // Car 3
                        0xFF7C3AED.toInt(), // Car 4
                        0xFF0891B2.toInt(), // Car 5
                        0xFFE11D48.toInt()  // Car 6
                    )
                    val baseAngle = sRad - PI.toFloat() / 2f
                    val stepRad = 0.088f
                    for (idx in carColors.indices.reversed()) {
                        val a = baseAngle - idx * stepRad
                        canvas.save()
                        canvas.rotate(Math.toDegrees(a.toDouble()).toFloat() + 90f)
                        canvas.translate(0f, -148f)
                        p.style = Paint.Style.FILL
                        p.color = carColors[idx]
                        val halfW = if (idx == 0) 9.5f else 8f
                        canvas.drawRoundRect(RectF(-halfW, -6f, halfW, 6f), 2.5f, 2.5f, p)
                        p.color = 0xFFFEF08A.toInt()
                        if (idx == 0) {
                            // Headlight & smokestack
                            canvas.drawCircle(halfW - 2f, 0f, 2f, p)
                            p.color = 0xFF1E293B.toInt()
                            canvas.drawCircle(-2f, 0f, 2.6f, p)
                        } else {
                            // Passenger windows
                            canvas.drawRect(-4.5f, -2.5f, -1f, 2.5f, p)
                            canvas.drawRect(1f, -2.5f, 4.5f, 2.5f, p)
                        }
                        canvas.restore()
                    }
                }
            }

            BuiltinRenderer.LIGHT_IVORY -> {
                p.shader = RadialGradient(0f, -20f, 180f,
                    intArrayOf(0xFFFFFDF7.toInt(), 0xFFF3EAD8.toInt(), 0xFFDFD0B3.toInt()),
                    floatArrayOf(0f, 0.7f, 1f), Shader.TileMode.CLAMP)
                canvas.drawRect(-180f, -180f, 180f, 180f, p)
                p.shader = null
                drawTicks(canvas, 166f, 60, 0xFF1E3A8A.toInt(), 2.2f)
                val numerals = arrayOf("XII", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI")
                numerals.forEachIndexed { i, lbl ->
                    val a = (i / 12f) * 2f * PI.toFloat() - PI.toFloat() / 2f
                    drawText(ctx, canvas, lbl, cos(a) * 136f, sin(a) * 136f, "playfair_display_700", 20f, 0xFF1E3A8A.toInt())
                }
                drawText(ctx, canvas, "Heritage", 0f, -74f, "great_vibes_400", 30f, 0xFF1E3A8A.toInt())
                drawText(ctx, canvas, dateLabel, 0f, 46f, "playfair_display_700", 12f, 0xFF475569.toInt())
                drawPercentBadge(ctx, canvas, 0f, 74f, state.battery, isLight = true, accent = 0xFF1D4ED8.toInt())
                drawHand(canvas, hRad, 84f, 10f, 0xFF1E3A8A.toInt(), 16f, HandStyle.SWORD)
                drawHand(canvas, mRad, 122f, 7f, 0xFF1D4ED8.toInt(), 20f, HandStyle.SWORD)
                if (state.showSecondHand) drawSecHand(canvas, sRad, 138f, 0xFFB45309.toInt())
                drawPivot(canvas, 0xFFB45309.toInt())
            }

            BuiltinRenderer.LIGHT_AZURE -> {
                p.shader = LinearGradient(0f, -180f, 0f, 180f,
                    intArrayOf(0xFFE0F2FE.toInt(), 0xFFF8FAFC.toInt(), 0xFFDBEAFE.toInt()),
                    floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
                canvas.drawRect(-180f, -180f, 180f, 180f, p)
                p.shader = null
                drawTicks(canvas, 166f, 60, 0xFF0369A1.toInt(), 2.1f)
                drawText(ctx, canvas, "$dateLabel · ${state.tempDisplay}", 0f, -104f, "rajdhani_700", 13f, 0xFF0369A1.toInt(), bold = true)
                drawText(ctx, canvas, "$hh:$mm", 0f, -64f, "playfair_display_700", 44f, 0xFF0F172A.toInt())
                // Dual speedometer gauges: BAT % and live HR BPM!
                drawSpeedometerGauge(ctx, canvas, -64f, 58f, 36f, state.battery / 100f, "${state.battery}%", isLight = true, baseCol = 0xFFCBD5E1.toInt(), progCol = 0xFF16A34A.toInt())
                drawSpeedometerGauge(ctx, canvas, 64f, 58f, 36f, ((state.hr - 40f) / 130f).coerceIn(0f, 1f), "${state.hr}", isLight = true, baseCol = 0xFFCBD5E1.toInt(), progCol = 0xFFE11D48.toInt())
                drawText(ctx, canvas, "BAT", -64f, 106f, "orbitron_700", 10f, 0xFF475569.toInt())
                drawText(ctx, canvas, "HR", 64f, 106f, "orbitron_700", 10f, 0xFF475569.toInt())
                drawHand(canvas, hRad, 78f, 9f, 0xFF0F172A.toInt(), 12f, HandStyle.BATON)
                drawHand(canvas, mRad, 116f, 6.5f, 0xFF0369A1.toInt(), 16f, HandStyle.BATON)
                if (state.showSecondHand) drawSecHand(canvas, sRad, 134f, 0xFFE11D48.toInt())
                drawPivot(canvas, 0xFF0369A1.toInt())
            }

            BuiltinRenderer.SPORT_MINT -> {
                p.shader = RadialGradient(0f, -10f, 180f,
                    intArrayOf(0xFFFFFFFF.toInt(), 0xFFECFDF5.toInt(), 0xFFA7F3D0.toInt()),
                    floatArrayOf(0f, 0.72f, 1f), Shader.TileMode.CLAMP)
                canvas.drawRect(-180f, -180f, 180f, 180f, p)
                p.shader = null
                // Top step arc & bottom HR arc
                p.style = Paint.Style.STROKE
                p.strokeCap = Paint.Cap.ROUND
                p.strokeWidth = 10f
                val stepPct = (state.steps.toFloat() / maxOf(1, state.stepTarget)).coerceIn(0f, 1f)
                p.color = 0xFFD1FAE5.toInt()
                canvas.drawArc(RectF(-156f, -156f, 156f, 156f), 200f, 140f, false, p)
                p.color = 0xFF059669.toInt()
                canvas.drawArc(RectF(-156f, -156f, 156f, 156f), 200f, 140f * stepPct, false, p)

                val batPct = state.battery / 100f
                p.color = 0xFFBFDBFE.toInt()
                canvas.drawArc(RectF(-156f, -156f, 156f, 156f), 20f, 140f, false, p)
                p.color = 0xFF0284C7.toInt()
                canvas.drawArc(RectF(-156f, -156f, 156f, 156f), 20f, 140f * batPct, false, p)

                drawText(ctx, canvas, "$dateLabel · ${state.tempDisplay}", 0f, -66f, "rajdhani_700", 15f, 0xFF065F46.toInt())
                drawText(ctx, canvas, "$hh:$mm", 0f, -10f, "oxanium_800", 62f, 0xFF064E3B.toInt())
                drawPercentBadge(ctx, canvas, -48f, 52f, state.battery, isLight = true, accent = 0xFF0284C7.toInt())
                drawText(ctx, canvas, "♥${state.hr} · ${state.steps}", 42f, 52f, "rajdhani_700", 16f, 0xFF064E3B.toInt())
                drawText(ctx, canvas, "${state.kcal} KCAL · ↑${state.solar.sunrise}", 0f, 92f, "share_tech_mono_400", 12f, 0xFF047857.toInt())
            }

            BuiltinRenderer.SCENE_COTTAGE -> {
                val isNight = hour24 < 6 || hour24 >= 19
                val isDusk = hour24 in 17..18 || hour24 in 6..7
                val topCol = when {
                    isNight -> 0xFF0F172A.toInt()
                    isDusk -> 0xFFF97316.toInt()
                    else -> 0xFF38BDF8.toInt()
                }
                val botCol = when {
                    isNight -> 0xFF1E3A8A.toInt()
                    isDusk -> 0xFFFDE68A.toInt()
                    else -> 0xFFBAE6FD.toInt()
                }
                p.shader = LinearGradient(0f, -180f, 0f, 80f, topCol, botCol, Shader.TileMode.CLAMP)
                canvas.drawRect(-180f, -180f, 180f, 180f, p)
                p.shader = null
                // Sun or Moon
                val celestialA = (if (isNight) 0.72f else ((hour24 - 6f) / 12f).coerceIn(0.1f, 0.9f)) * PI.toFloat()
                val cx = -cos(celestialA) * 110f
                val cy = -10f - sin(celestialA) * 90f
                p.color = if (isNight) 0xFFE2E8F0.toInt() else 0xFFFDE047.toInt()
                canvas.drawCircle(cx, cy, if (isNight) 16f else 22f, p)
                // Hills
                p.color = if (isNight) 0xFF0F2922.toInt() else 0xFF15803D.toInt()
                canvas.drawOval(RectF(-220f, 46f, 220f, 220f), p)
                // House body + roof + lit windows at night
                p.color = if (isNight) 0xFFCBD5E1.toInt() else 0xFFF8FAFC.toInt()
                canvas.drawRect(-30f, 22f, 30f, 70f, p)
                val roof = Path().apply { moveTo(-38f, 24f); lineTo(0f, -8f); lineTo(38f, 24f); close() }
                p.color = 0xFFB91C1C.toInt()
                canvas.drawPath(roof, p)
                p.color = if (isNight || isDusk) 0xFFFDE047.toInt() else 0xFF0EA5E9.toInt()
                canvas.drawRect(-18f, 36f, -4f, 52f, p)
                canvas.drawRect(4f, 36f, 18f, 52f, p)
                // Readout
                drawText(ctx, canvas, "$dateLabel · ${state.tempDisplay}", 0f, -104f, "rajdhani_700", 14f, 0xFFFFFFFF.toInt())
                drawText(ctx, canvas, "$hh:$mm", 0f, -60f, "oxanium_800", 52f, 0xFFFFFFFF.toInt())
                drawText(ctx, canvas, "↑${state.solar.sunrise} ↓${state.solar.sunset} · BAT ${state.battery}%", 0f, 114f, "share_tech_mono_400", 11f, 0xFFF1F5F9.toInt())
            }

            BuiltinRenderer.FESTIVAL_LANTERN -> {
                p.shader = RadialGradient(0f, 0f, 180f, 0xFF7C2D12.toInt(), 0xFF1C0A00.toInt(), Shader.TileMode.CLAMP)
                canvas.drawRect(-180f, -180f, 180f, 180f, p)
                p.shader = null
                for (i in 0 until 12) {
                    val a = (i / 12f) * 2f * PI.toFloat() + sec * 0.03f
                    val lx = cos(a) * 124f
                    val ly = sin(a) * 124f
                    p.color = 0x66F59E0B
                    canvas.drawCircle(lx, ly, 16f, p)
                    p.color = 0xFFFDE047.toInt()
                    canvas.drawCircle(lx, ly, 6f, p)
                }
                drawText(ctx, canvas, "$hh:$mm", 0f, -8f, "playfair_display_700", 56f, 0xFFFEF08A.toInt())
                drawText(ctx, canvas, "$dateLabel · BAT ${state.battery}%", 0f, 44f, "rajdhani_700", 15f, 0xFFFDBA74.toInt())
            }

            BuiltinRenderer.RETRO_ARCADE -> {
                canvas.drawColor(0xFF090418.toInt())
                p.style = Paint.Style.STROKE
                p.strokeWidth = 3f
                p.color = 0xFFEC4899.toInt()
                canvas.drawCircle(0f, 0f, 160f, p)
                p.color = 0xFF22D3EE.toInt()
                canvas.drawCircle(0f, 0f, 148f, p)
                drawText(ctx, canvas, "SCORE ${state.steps}", 0f, -72f, "bungee_400", 15f, 0xFFFDE047.toInt())
                drawText(ctx, canvas, "$hh:$mm", 0f, -4f, "bungee_400", 54f, 0xFF22D3EE.toInt())
                drawText(ctx, canvas, "HP ${state.battery}%  ♥${state.hr}", 0f, 58f, "bungee_400", 14f, 0xFFEC4899.toInt())
                drawText(ctx, canvas, dateLabel, 0f, 92f, "share_tech_mono_400", 13f, 0xFFA5B4FC.toInt())
            }

            BuiltinRenderer.HERO_SHIELD -> {
                p.style = Paint.Style.FILL
                p.color = 0xFFDC2626.toInt(); canvas.drawCircle(0f, 0f, 180f, p)
                p.color = 0xFFE2E8F0.toInt(); canvas.drawCircle(0f, 0f, 142f, p)
                p.color = 0xFFDC2626.toInt(); canvas.drawCircle(0f, 0f, 108f, p)
                p.color = 0xFF1D4ED8.toInt(); canvas.drawCircle(0f, 0f, 76f, p)
                drawText(ctx, canvas, "★", 0f, -4f, "orbitron_900", 72f, 0xFFFFFFFF.toInt())
                drawText(ctx, canvas, "$hh:$mm", 0f, -118f, "orbitron_900", 24f, 0xFFFFFFFF.toInt())
                drawText(ctx, canvas, "♥${state.hr} · ${state.battery}%", 0f, 120f, "rajdhani_700", 15f, 0xFFFFFFFF.toInt())
                drawHand(canvas, hRad, 80f, 10f, 0xFFFFFFFF.toInt(), 14f, HandStyle.SWORD)
                drawHand(canvas, mRad, 118f, 7f, 0xFFFFFFFF.toInt(), 18f, HandStyle.SWORD)
                if (state.showSecondHand) drawSecHand(canvas, sRad, 138f, 0xFFFDE047.toInt())
                drawPivot(canvas, 0xFF0F172A.toInt())
            }

            BuiltinRenderer.SPACE_ORBIT -> {
                p.shader = RadialGradient(0f, 0f, 180f, 0xFF0F2A4A.toInt(), 0xFF020617.toInt(), Shader.TileMode.CLAMP)
                canvas.drawRect(-180f, -180f, 180f, 180f, p)
                p.shader = null
                p.style = Paint.Style.STROKE
                p.strokeWidth = 3f
                p.color = 0xFF38BDF8.toInt()
                canvas.save(); canvas.rotate(-18f)
                canvas.drawOval(RectF(-150f, -46f, 150f, 46f), p)
                canvas.restore()
                drawText(ctx, canvas, dateLabel, 0f, -72f, "audiowide_400", 14f, 0xFF7DD3FC.toInt())
                drawText(ctx, canvas, "$hh:$mm", 0f, -8f, "audiowide_400", 54f, 0xFFFFFFFF.toInt())
                drawText(ctx, canvas, "BAT ${state.battery}% · ↑${state.solar.sunrise}", 0f, 72f, "share_tech_mono_400", 12f, 0xFF38BDF8.toInt())
            }

            BuiltinRenderer.CUSTOM -> {
                drawCustomDial(ctx, canvas, CustomDialConfig(), state, hh, mm, dateLabel, hRad, mRad, sRad, overridePhoto)
            }
        }

        canvas.restore()
    }

    private fun drawCustomDial(
        ctx: Context,
        canvas: Canvas,
        cfg: CustomDialConfig,
        state: LiveWatchState,
        hh: String,
        mm: String,
        dateLabel: String,
        hRad: Float,
        mRad: Float,
        sRad: Float,
        overridePhoto: Bitmap?
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // Background fill
        p.shader = RadialGradient(
            0f, -20f, 180f,
            cfg.bgColorHex,
            if (cfg.isLight) 0xFFD1D5DB.toInt() else 0xFF020617.toInt(),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(-180f, -180f, 180f, 180f, p)
        p.shader = null

        val photo = overridePhoto ?: cfg.photoUriString?.let { getUriBitmap(ctx, it) }
        if (photo != null) {
            canvas.drawBitmap(photo, null, RectF(-180f, -180f, 180f, 180f), p)
            p.color = Color.argb((cfg.dimAlpha * 255).toInt().coerceIn(0, 220), 0, 0, 0)
            canvas.drawRect(-180f, -180f, 180f, 180f, p)
        }

        val ink = if (cfg.isLight && photo == null) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt()

        // Scale markers
        when (cfg.scaleStyle) {
            ScaleStyle.BATON -> drawTicks(canvas, 166f, 60, ink, 2.6f)
            ScaleStyle.TACHY -> drawTicks(canvas, 166f, 60, cfg.accentColorHex, 2.0f)
            ScaleStyle.COMPASS -> {
                drawTicks(canvas, 166f, 60, ink, 1.8f)
                drawText(ctx, canvas, "N", 0f, -138f, "orbitron_700", 14f, cfg.accentColorHex)
                drawText(ctx, canvas, "S", 0f, 138f, "orbitron_700", 14f, cfg.accentColorHex)
                drawText(ctx, canvas, "E", 138f, 0f, "orbitron_700", 14f, cfg.accentColorHex)
                drawText(ctx, canvas, "W", -138f, 0f, "orbitron_700", 14f, cfg.accentColorHex)
            }
            ScaleStyle.ARABIC -> {
                drawText(ctx, canvas, "12", 0f, -136f, "oxanium_800", 22f, ink)
                drawText(ctx, canvas, "6", 0f, 136f, "oxanium_800", 22f, ink)
                drawText(ctx, canvas, "3", 136f, 0f, "oxanium_800", 22f, ink)
                drawText(ctx, canvas, "9", -136f, 0f, "oxanium_800", 22f, ink)
            }
            ScaleStyle.ROMAN -> {
                val r = arrayOf("XII", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI")
                r.forEachIndexed { i, lbl ->
                    val a = (i / 12f) * 2f * PI.toFloat() - PI.toFloat() / 2f
                    drawText(ctx, canvas, lbl, cos(a) * 142f, sin(a) * 142f, "playfair_display_700", 18f, ink)
                }
            }
            ScaleStyle.MINIMAL -> {
                p.style = Paint.Style.FILL
                p.color = cfg.accentColorHex
                for (i in 0 until 12) {
                    val a = (i / 12f) * 2f * PI.toFloat() - PI.toFloat() / 2f
                    canvas.drawCircle(cos(a) * 160f, sin(a) * 160f, 3.2f, p)
                }
            }
            ScaleStyle.NONE -> Unit
        }

        // Samsung-style 4-part edge complications (auto-deduped against dial battery widget!)
        val dedupedEdges = cfg.edges.deduped(excludeBattery = cfg.compType != BatteryCompType.NONE)
        if (cfg.useEdges) {
            drawEdgeComplications(ctx, canvas, dedupedEdges, state)
        }

        // Date
        val dp = cfg.datePart
        drawText(
            ctx, canvas, dateLabel, 0f,
            if (cfg.layout == DialLayout.HYBRID) -82f else -68f,
            dp.fontKey, dp.sizeSp.toFloat().coerceIn(9f, 20f), dp.colorHex, dp.bold, dp.italic
        )

        // Digital main time (for Hybrid & Digital)
        if (cfg.layout == DialLayout.DIGITAL || cfg.layout == DialLayout.HYBRID) {
            val tp = cfg.timePart
            val yy = if (cfg.layout == DialLayout.HYBRID) -44f else -8f
            val maxSz = if (cfg.layout == DialLayout.HYBRID) 46f else 66f
            drawText(
                ctx, canvas, "$hh:$mm", 0f, yy,
                tp.fontKey, tp.sizeSp.toFloat().coerceIn(18f, maxSz), tp.colorHex, tp.bold, tp.italic
            )
        }

        // Generalized Battery Complication (Bar / Speedo / Percent / None)
        when (cfg.compType) {
            BatteryCompType.BAR -> {
                when (cfg.barStyle) {
                    BarStyle.ARC -> drawSegmentedArc(canvas, 134f, cfg.barCount, state.battery / 100f, cfg.barBaseColorHex, cfg.barProgColorHex)
                    BarStyle.VERTICAL -> drawSegmentedVertical(canvas, -110f, 44f, 16f, 92f, cfg.barCount, state.battery / 100f, cfg.barBaseColorHex, cfg.barProgColorHex)
                    BarStyle.SLANTED -> drawSegmentedLinear(canvas, -76f, 96f, 152f, 12f, cfg.barCount, state.battery / 100f, cfg.barBaseColorHex, cfg.barProgColorHex, slant = 5f)
                    BarStyle.LINEAR -> drawSegmentedLinear(canvas, -76f, 96f, 152f, 12f, cfg.barCount, state.battery / 100f, cfg.barBaseColorHex, cfg.barProgColorHex)
                }
                drawText(ctx, canvas, "BAT ${state.battery}%", 0f, 122f, cfg.batPart.fontKey, cfg.batPart.sizeSp.toFloat().coerceIn(9f, 16f), cfg.barProgColorHex, cfg.batPart.bold, cfg.batPart.italic)
            }
            BatteryCompType.SPEEDO -> {
                drawSpeedometerGauge(ctx, canvas, 0f, 84f, 34f, state.battery / 100f, "${state.battery}%", isLight = cfg.isLight, baseCol = cfg.barBaseColorHex, progCol = cfg.barProgColorHex)
            }
            BatteryCompType.PERCENT -> {
                drawPercentBadge(ctx, canvas, 0f, 102f, state.battery, isLight = cfg.isLight, accent = cfg.barProgColorHex)
            }
            BatteryCompType.NONE -> Unit
        }

        // Center-dial mini complications only if NOT already displayed on edge slots
        val edgeVals = if (cfg.useEdges) dedupedEdges.values() else emptyList()
        if (cfg.layout == DialLayout.DIGITAL) {
            val row = mutableListOf<Pair<String, PartStyle>>()
            if (EdgeComp.HR !in edgeVals) row.add("♥${state.hr}" to cfg.hrPart)
            if (EdgeComp.STEPS !in edgeVals) row.add("${state.steps}" to cfg.stepsPart)
            if (row.isNotEmpty()) {
                val gap = 74f
                val startX = -((row.size - 1) * gap) / 2f
                row.forEachIndexed { idx, (label, ps) ->
                    drawText(ctx, canvas, label, startX + idx * gap, 54f, ps.fontKey, ps.sizeSp.toFloat().coerceIn(10f, 18f), ps.colorHex, ps.bold, ps.italic)
                }
            }
            if (EdgeComp.SUN !in edgeVals) {
                val sp = cfg.sunPart
                drawText(ctx, canvas, "↑${state.solar.sunrise} ↓${state.solar.sunset}", 0f, 76f, sp.fontKey, sp.sizeSp.toFloat().coerceIn(9f, 15f), sp.colorHex, sp.bold, sp.italic)
            }
        }

        // Watch hands (respects custom color tint & second hand toggle!)
        if (cfg.layout != DialLayout.DIGITAL && cfg.handStyle != HandStyle.NONE) {
            val hCol = cfg.handColorHex ?: ink
            val sCol = cfg.secColorHex ?: cfg.accentColorHex
            drawHand(canvas, hRad, 84f, 10.5f, hCol, 16f, cfg.handStyle)
            drawHand(canvas, mRad, 122f, 7.5f, hCol, 20f, cfg.handStyle)
            if (state.showSecondHand) drawSecHand(canvas, sRad, 138f, sCol)
            drawPivot(canvas, sCol)
        }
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
            val pillRect = RectF(-166f, -166f, 166f, 166f)
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = 17f
            p.color = 0xCC0F172A.toInt()
            canvas.drawArc(pillRect, startDeg, sweepDeg, false, p)
            p.strokeWidth = 4f
            p.color = col
            canvas.drawArc(RectF(-173f, -173f, 173f, 173f), startDeg + 4f, (sweepDeg - 8f) * pct, false, p)

            val midDeg = startDeg + sweepDeg / 2f
            val midRad = Math.toRadians(midDeg.toDouble()).toFloat()
            val tx = cos(midRad) * 150f
            val ty = sin(midRad) * 150f
            canvas.save()
            canvas.translate(tx, ty)
            val rot = when {
                midDeg in 0f..180f -> midDeg - 90f
                else -> midDeg + 90f
            }
            canvas.rotate(rot)
            drawText(ctx, canvas, text, 0f, 0f, "share_tech_mono_400", 8.5f, 0xFFF8FAFC.toInt(), bold = true)
            canvas.restore()
        }
    }

    private fun drawSpeedometerGauge(
        ctx: Context,
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        pct: Float,
        valueText: String,
        isLight: Boolean,
        baseCol: Int,
        progCol: Int
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.save()
        canvas.translate(cx, cy)
        p.style = Paint.Style.FILL
        p.color = if (isLight) 0xE6FFFFFF.toInt() else 0xDD0A0E16.toInt()
        canvas.drawCircle(0f, 0f, r + 8f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.6f
        p.color = if (isLight) 0x330F172A else 0x40E2E8F0
        canvas.drawCircle(0f, 0f, r + 8f, p)

        val rect = RectF(-r, -r, r, r)
        val clamped = pct.coerceIn(0f, 1f)
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = 5.5f
        p.color = baseCol
        canvas.drawArc(rect, 140f, 260f, false, p)
        p.color = progCol
        canvas.drawArc(rect, 140f, 260f * clamped.coerceAtLeast(0.02f), false, p)

        // Ticks
        p.strokeWidth = 1.2f
        p.color = if (isLight) 0x880F172A.toInt() else 0x88FFFFFF.toInt()
        for (i in 0..8) {
            val a = Math.toRadians(140.0 + 260.0 * (i / 8.0)).toFloat()
            canvas.drawLine(cos(a) * (r - 8f), sin(a) * (r - 8f), cos(a) * (r - 3f), sin(a) * (r - 3f), p)
        }
        // Needle
        val needleDeg = 140f + 260f * clamped
        canvas.save()
        canvas.rotate(needleDeg)
        val needle = Path().apply { moveTo(-6f, -2.5f); lineTo(r - 5f, 0f); lineTo(-6f, 2.5f); close() }
        p.style = Paint.Style.FILL
        p.color = 0xFFEF4444.toInt()
        canvas.drawPath(needle, p)
        canvas.restore()

        p.color = if (isLight) 0xFF1E293B.toInt() else 0xFFF8FAFC.toInt()
        canvas.drawCircle(0f, 0f, 4f, p)
        drawText(ctx, canvas, valueText, 0f, r * 0.56f, "oxanium_700", 11f, if (isLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt())
        canvas.restore()
    }

    private fun drawPercentBadge(ctx: Context, canvas: Canvas, cx: Float, cy: Float, battery: Int, isLight: Boolean, accent: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = RectF(cx - 34f, cy - 12f, cx + 34f, cy + 12f)
        p.style = Paint.Style.FILL
        p.color = if (isLight) 0x220F172A else 0x33FFFFFF
        canvas.drawRoundRect(rect, 12f, 12f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.4f
        p.color = accent
        canvas.drawRoundRect(rect, 12f, 12f, p)
        // Mini battery icon
        canvas.drawRoundRect(RectF(cx - 24f, cy - 5f, cx - 12f, cy + 5f), 2f, 2f, p)
        p.style = Paint.Style.FILL
        p.color = accent
        val fillW = 9f * (battery / 100f).coerceIn(0.05f, 1f)
        canvas.drawRect(cx - 22.5f, cy - 3.5f, cx - 22.5f + fillW, cy + 3.5f, p)
        drawText(ctx, canvas, "$battery%", cx + 10f, cy, "oxanium_700", 11f, if (isLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt())
    }

    private fun drawSegmentedLinear(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, count: Int, pct: Float, baseCol: Int, progCol: Int, slant: Float = 0f) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val gap = 3.2f
        val segW = (w - gap * (count - 1)) / count
        val lit = (pct * count).roundToInt().coerceIn(0, count)
        for (i in 0 until count) {
            val sx = x + i * (segW + gap)
            p.color = if (i < lit) progCol else baseCol
            val path = Path().apply {
                moveTo(sx + slant, y)
                lineTo(sx + segW + slant, y)
                lineTo(sx + segW, y + h)
                lineTo(sx, y + h)
                close()
            }
            canvas.drawPath(path, p)
        }
    }

    private fun drawSegmentedVertical(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, count: Int, pct: Float, baseCol: Int, progCol: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val gap = 3f
        val segH = (h - gap * (count - 1)) / count
        val lit = (pct * count).roundToInt().coerceIn(0, count)
        for (i in 0 until count) {
            val sy = y + h - (i + 1) * segH - i * gap
            p.color = if (i < lit) progCol else baseCol
            canvas.drawRoundRect(RectF(x, sy, x + w, sy + segH), 2f, 2f, p)
        }
    }

    private fun drawSegmentedArc(canvas: Canvas, r: Float, count: Int, pct: Float, baseCol: Int, progCol: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 8f
            strokeCap = Paint.Cap.BUTT
        }
        val sweepTotal = 240f
        val gap = 3f
        val segSweep = (sweepTotal - gap * (count - 1)) / count
        val lit = (pct * count).roundToInt().coerceIn(0, count)
        val rect = RectF(-r, -r, r, r)
        for (i in 0 until count) {
            p.color = if (i < lit) progCol else baseCol
            canvas.drawArc(rect, 150f + i * (segSweep + gap), segSweep, false, p)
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
        canvas.save()
        canvas.rotate(Math.toDegrees(angleRad.toDouble()).toFloat())
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            setShadowLayer(4f, 0f, 2f, 0x66000000)
        }
        when (style) {
            HandStyle.SWORD, HandStyle.AMBER_ARROW -> {
                val path = Path().apply {
                    moveTo(0f, -length)
                    lineTo(width / 2f, -length * 0.25f)
                    lineTo(width * 0.35f, tail)
                    lineTo(-width * 0.35f, tail)
                    lineTo(-width / 2f, -length * 0.25f)
                    close()
                }
                p.style = Paint.Style.FILL
                canvas.drawPath(path, p)
            }
            HandStyle.SKELETON, HandStyle.PERFORATED -> {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.6f
                canvas.drawRoundRect(RectF(-width / 2f, -length, width / 2f, tail), width / 2f, width / 2f, p)
            }
            HandStyle.CAMO_GREEN -> {
                p.style = Paint.Style.FILL
                p.color = 0xFF84CC16.toInt()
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
        canvas.save()
        canvas.rotate(Math.toDegrees(angleRad.toDouble()).toFloat())
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            strokeWidth = 2.2f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(0f, 22f, 0f, -length, p)
        p.style = Paint.Style.FILL
        canvas.drawCircle(0f, -length * 0.72f, 3.6f, p)
        canvas.restore()
    }

    private fun drawPivot(canvas: Canvas, accent: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        p.color = 0xFF0F172A.toInt()
        canvas.drawCircle(0f, 0f, 6.5f, p)
        p.color = accent
        canvas.drawCircle(0f, 0f, 3f, p)
    }

    private fun drawText(
        ctx: Context,
        canvas: Canvas,
        text: String,
        cx: Float,
        cy: Float,
        fontKey: String,
        size: Float,
        color: Int,
        bold: Boolean = false,
        italic: Boolean = false
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.textSize = size
            this.textAlign = Paint.Align.CENTER
            this.typeface = getTypeface(ctx, fontKey, bold, italic)
        }
        val fm = p.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) / 2f
        canvas.drawText(text, cx, baseline, p)
    }
}
