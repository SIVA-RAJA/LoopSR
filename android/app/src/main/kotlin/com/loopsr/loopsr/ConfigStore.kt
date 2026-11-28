package com.loopsr.loopsr

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class SavedTarget(
    val id: Int,
    val isSwipe: Boolean,
    val x: Int,
    val y: Int,
    val endX: Int,
    val endY: Int,
    val delayMs: Long,
    val swipeDurationMs: Long,
)

data class SavedConfig(
    val name: String,
    val commonDelayMs: Long,
    val stopMode: StopMode,
    val fixedTimeMs: Long,
    val targets: List<SavedTarget>,
)

object ConfigStore {
    private const val PREFS_NAME = "loopsr_configs"
    private const val KEY_CONFIGS = "configs"

    fun listConfigs(context: Context): List<SavedConfig> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_CONFIGS, "[]") ?: "[]"
        val arr = try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
        val result = mutableListOf<SavedConfig>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val name = obj.optString("name", "").trim()
            if (name.isEmpty()) continue
            val targetsArr = obj.optJSONArray("targets") ?: JSONArray()
            val targets = mutableListOf<SavedTarget>()
            for (j in 0 until targetsArr.length()) {
                val t = targetsArr.optJSONObject(j) ?: continue
                targets.add(
                    SavedTarget(
                        id = t.optInt("id", j + 1),
                        isSwipe = t.optBoolean("isSwipe", false),
                        x = t.optInt("x", 0),
                        y = t.optInt("y", 0),
                        endX = t.optInt("endX", 0),
                        endY = t.optInt("endY", 0),
                        delayMs = t.optLong("delayMs", 500L).coerceAtLeast(50L),
                        swipeDurationMs = t.optLong("swipeDurationMs", 500L).coerceAtLeast(100L),
                    )
                )
            }
            result.add(
                SavedConfig(
                    name = name,
                    commonDelayMs = obj.optLong("commonDelayMs", 500L).coerceAtLeast(50L),
                    stopMode = if (obj.optString("stopMode") == "fixedTime") {
                        StopMode.FIXED_TIME
                    } else {
                        StopMode.INDEFINITELY
                    },
                    fixedTimeMs = obj.optLong("fixedTimeMs", 300_000L).coerceAtLeast(1000L),
                    targets = targets,
                )
            )
        }
        return result
    }

    fun saveConfig(context: Context, config: SavedConfig) {
        val existing = listConfigs(context).filterNot { it.name == config.name }.toMutableList()
        existing.add(0, config)
        persist(context, existing)
    }

    fun getConfig(context: Context, name: String): SavedConfig? {
        return listConfigs(context).firstOrNull { it.name == name }
    }

    fun deleteConfig(context: Context, name: String) {
        val filtered = listConfigs(context).filterNot { it.name == name }
        persist(context, filtered)
    }

    private fun persist(context: Context, configs: List<SavedConfig>) {
        val arr = JSONArray()
        for (cfg in configs) {
            val targetsArr = JSONArray()
            for (t in cfg.targets) {
                targetsArr.put(
                    JSONObject().apply {
                        put("id", t.id)
                        put("isSwipe", t.isSwipe)
                        put("x", t.x)
                        put("y", t.y)
                        put("endX", t.endX)
                        put("endY", t.endY)
                        put("delayMs", t.delayMs)
                        put("swipeDurationMs", t.swipeDurationMs)
                    }
                )
            }
            arr.put(
                JSONObject().apply {
                    put("name", cfg.name)
                    put("commonDelayMs", cfg.commonDelayMs)
                    put("stopMode", if (cfg.stopMode == StopMode.FIXED_TIME) "fixedTime" else "indefinitely")
                    put("fixedTimeMs", cfg.fixedTimeMs)
                    put("targets", targetsArr)
                }
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CONFIGS, arr.toString())
            .apply()
    }
}
