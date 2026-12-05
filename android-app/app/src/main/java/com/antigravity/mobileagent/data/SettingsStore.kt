package com.antigravity.mobileagent.data

import android.content.Context
import com.antigravity.mobileagent.agent.AntigravityModel
import com.antigravity.mobileagent.model.AgentSettings
import org.json.JSONArray
import org.json.JSONObject
import com.antigravity.mobileagent.model.ThemeMode

object SettingsStore {
    private const val PREF_NAME = "antigravity_mobile_agent_prefs"

    fun load(context: Context): AgentSettings {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val initial = AgentSettings()

        return AgentSettings(
            model = prefs.getString("model", "").orEmpty(),
            includeScreenshot = prefs.getBoolean("include_screenshot", initial.includeScreenshot),
            maxSteps = prefs.getInt("max_steps", initial.maxSteps),
            onboardingDone = prefs.getBoolean("onboarding_done", initial.onboardingDone),
            accentColor = prefs.getInt("accent_color", initial.accentColor),
            cursorColor = prefs.getInt("cursor_color", initial.cursorColor),
            showCursor = prefs.getBoolean("show_cursor", initial.showCursor),
            themeMode = ThemeMode.valueOf(prefs.getString("theme_mode", initial.themeMode.name).orEmpty()),
        )
    }

    /** Cached model list for [email]; empty when nothing was fetched yet for that account. */
    fun loadModels(context: Context, email: String): List<AntigravityModel> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        if (prefs.getString("models_email", null) != email) return emptyList()
        val raw = prefs.getString("models_json", null) ?: return emptyList()
        val arr = JSONArray(raw)
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            AntigravityModel(o.getString("id"), o.getString("name"))
        }
    }

    fun saveModels(context: Context, email: String, models: List<AntigravityModel>) {
        val arr = JSONArray()
        models.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.displayName)) }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putString("models_email", email)
            .putString("models_json", arr.toString())
            .apply()
    }

    fun clearModels(context: Context) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .remove("models_email").remove("models_json").apply()
    }

    fun save(context: Context, settings: AgentSettings) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().apply {
            putString("model", settings.model.trim())
            putBoolean("include_screenshot", settings.includeScreenshot)
            putInt("max_steps", settings.maxSteps.coerceIn(1, 100))
            putBoolean("onboarding_done", settings.onboardingDone)
            putInt("accent_color", settings.accentColor)
            putInt("cursor_color", settings.cursorColor)
            putBoolean("show_cursor", settings.showCursor)
            putString("theme_mode", settings.themeMode.name)
            apply()
        }
    }
}
