package com.sk55.studio.data

import android.content.Context
import com.sk55.studio.model.AppThemeId
import com.sk55.studio.model.ExtractedAsset
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class StudioPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("sk55_studio_prefs", Context.MODE_PRIVATE)
    private val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun loadTheme(): AppThemeId = AppThemeId.fromName(prefs.getString("theme_id", null))
    fun saveTheme(themeId: AppThemeId) = prefs.edit().putString("theme_id", themeId.name).apply()

    fun loadFavorites(): Set<String> =
        prefs.getStringSet("favorites", null)?.toSet() ?: Catalog.DEFAULT_FAVORITES
    fun saveFavorites(ids: Set<String>) = prefs.edit().putStringSet("favorites", ids).apply()

    fun loadActiveFaceId(): String = prefs.getString("active_face_id", "titanium-mech") ?: "titanium-mech"
    fun saveActiveFaceId(id: String) = prefs.edit().putString("active_face_id", id).apply()

    fun loadShowSecondHand(): Boolean = prefs.getBoolean("show_sec_hand", true)
    fun saveShowSecondHand(show: Boolean) = prefs.edit().putBoolean("show_sec_hand", show).apply()

    fun loadStepTarget(): Int = prefs.getInt("step_target", 8000).coerceIn(1000, 50000)
    fun saveStepTarget(target: Int) = prefs.edit().putInt("step_target", target.coerceIn(1000, 50000)).apply()

    fun loadStepsToday(): Int {
        val today = dateFmt.format(Date())
        val last = prefs.getString("steps_date", null)
        return if (last != today) {
            // Auto-reset at 12:00 midnight!
            prefs.edit().putString("steps_date", today).putInt("steps_today", 0).apply()
            0
        } else {
            prefs.getInt("steps_today", 6601)
        }
    }

    fun saveStepsToday(steps: Int) {
        prefs.edit()
            .putString("steps_date", dateFmt.format(Date()))
            .putInt("steps_today", steps.coerceAtLeast(0))
            .apply()
    }

    fun seedStepsIfFirstLaunch(): Int {
        if (!prefs.contains("steps_date")) {
            saveStepsToday(6601)
            return 6601
        }
        return loadStepsToday()
    }

    fun loadCityKey(): String = prefs.getString("city_key", "bengaluru") ?: "bengaluru"
    fun saveCityKey(key: String) = prefs.edit().putString("city_key", key).apply()

    fun loadTempUnit(): String = prefs.getString("temp_unit", "C") ?: "C"
    fun saveTempUnit(u: String) = prefs.edit().putString("temp_unit", u).apply()

    fun loadLibraryFonts(): List<ExtractedAsset> = loadAssets("lib_fonts")
    fun saveLibraryFonts(list: List<ExtractedAsset>) = saveAssets("lib_fonts", list)

    fun loadLibraryHands(): List<ExtractedAsset> = loadAssets("lib_hands")
    fun saveLibraryHands(list: List<ExtractedAsset>) = saveAssets("lib_hands", list)

    private fun loadAssets(key: String): List<ExtractedAsset> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                ExtractedAsset(obj.getString("name"), obj.getString("detail"), obj.getString("key"))
            }
        }.getOrDefault(emptyList())
    }

    private fun saveAssets(key: String, list: List<ExtractedAsset>) {
        val arr = JSONArray()
        for (a in list) {
            arr.put(JSONObject().apply {
                put("name", a.name)
                put("detail", a.detail)
                put("key", a.key)
            })
        }
        prefs.edit().putString(key, arr.toString()).apply()
    }
}
