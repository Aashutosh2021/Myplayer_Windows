package com.example.myplayer.stems.data

import android.content.Context
import com.example.myplayer.stems.model.StemGestureLoopMode
import com.example.myplayer.stems.model.StemGesturePreset
import com.example.myplayer.stems.model.StemPathKeyframe
import com.example.myplayer.stems.model.StemRecordedGesture
import com.example.myplayer.stems.model.StemSpatial8dConfig
import com.example.myplayer.stems.model.StemSpatialPoint
import com.example.myplayer.stems.model.StemType
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists the active Manual 3D stem layout + user-recorded gesture paths,
 * as well as named reusable Manual 3D choreography presets across app restarts.
 */
@Singleton
class StemGesturePresetStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    data class ActiveManual3dState(
        val manualPositions: Map<StemType, StemSpatialPoint>,
        val recordedGestures: Map<StemType, StemRecordedGesture>
    )

    fun loadActiveState(): ActiveManual3dState? {
        val raw = prefs.getString(KEY_ACTIVE_STATE, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            ActiveManual3dState(
                manualPositions = parsePositions(obj.optJSONObject("positions")),
                recordedGestures = parseGestures(obj.optJSONObject("gestures"))
            )
        }.getOrNull()
    }

    fun saveActiveState(
        manualPositions: Map<StemType, StemSpatialPoint>,
        recordedGestures: Map<StemType, StemRecordedGesture>
    ) {
        val obj = JSONObject().apply {
            put("positions", serializePositions(manualPositions))
            put("gestures", serializeGestures(recordedGestures))
        }
        prefs.edit().putString(KEY_ACTIVE_STATE, obj.toString()).apply()
    }

    fun loadPresets(): List<StemGesturePreset> {
        val raw = prefs.getString(KEY_PRESETS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = obj.optString("name").takeIf { it.isNotBlank() } ?: continue
                    add(
                        StemGesturePreset(
                            id = id,
                            name = name,
                            manualPositions = parsePositions(obj.optJSONObject("positions")),
                            recordedGestures = parseGestures(obj.optJSONObject("gestures"))
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun savePreset(
        name: String,
        manualPositions: Map<StemType, StemSpatialPoint>,
        recordedGestures: Map<StemType, StemRecordedGesture>
    ): List<StemGesturePreset> {
        val trimmed = name.trim().ifBlank { "Custom 3D" }.take(32)
        val existing = loadPresets().toMutableList()
        val preset = StemGesturePreset(
            id = UUID.randomUUID().toString(),
            name = trimmed,
            manualPositions = manualPositions,
            recordedGestures = recordedGestures.filterValues { it.isValid() }
        )
        // Replace any preset with the exact same name (case-insensitive)
        existing.removeAll { it.name.equals(trimmed, ignoreCase = true) }
        existing.add(0, preset)
        val capped = existing.take(MAX_PRESETS)
        persistPresets(capped)
        return capped
    }

    fun deletePreset(presetId: String): List<StemGesturePreset> {
        val next = loadPresets().filterNot { it.id == presetId }
        persistPresets(next)
        return next
    }

    private fun persistPresets(presets: List<StemGesturePreset>) {
        val arr = JSONArray()
        for (p in presets) {
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("positions", serializePositions(p.manualPositions))
                    put("gestures", serializeGestures(p.recordedGestures))
                }
            )
        }
        prefs.edit().putString(KEY_PRESETS, arr.toString()).apply()
    }

    private fun serializePositions(map: Map<StemType, StemSpatialPoint>): JSONObject {
        val obj = JSONObject()
        for (stem in StemType.ORDERED) {
            val pt = map[stem] ?: continue
            obj.put(
                stem.id,
                JSONObject().apply {
                    put("x", pt.x.toDouble())
                    put("y", pt.y.toDouble())
                    put("z", pt.z.toDouble())
                }
            )
        }
        return obj
    }

    private fun parsePositions(obj: JSONObject?): Map<StemType, StemSpatialPoint> {
        val defaults = StemSpatial8dConfig.defaultManualPositions()
        if (obj == null) return defaults
        return StemType.ORDERED.associateWith { stem ->
            val p = obj.optJSONObject(stem.id)
            if (p != null) {
                StemSpatialPoint(
                    x = p.optDouble("x", defaults.getValue(stem).x.toDouble()).toFloat().coerceIn(-1f, 1f),
                    y = p.optDouble("y", defaults.getValue(stem).y.toDouble()).toFloat().coerceIn(0f, 1f),
                    z = p.optDouble("z", defaults.getValue(stem).z.toDouble()).toFloat().coerceIn(-1f, 1f)
                )
            } else {
                defaults.getValue(stem)
            }
        }
    }

    private fun serializeGestures(map: Map<StemType, StemRecordedGesture>): JSONObject {
        val obj = JSONObject()
        for (stem in StemType.ORDERED) {
            val g = map[stem]?.takeIf { it.isValid() } ?: continue
            val kArr = JSONArray()
            for (k in g.keyframes) {
                kArr.put(
                    JSONArray().apply {
                        put(k.timeMs)
                        put(k.x.toDouble())
                        put(k.y.toDouble())
                        put(k.z.toDouble())
                    }
                )
            }
            obj.put(
                stem.id,
                JSONObject().apply {
                    put("durationMs", g.durationMs)
                    put("loopMode", g.loopMode.name)
                    put("speed", g.speedMultiplier.toDouble())
                    put("frames", kArr)
                }
            )
        }
        return obj
    }

    private fun parseGestures(obj: JSONObject?): Map<StemType, StemRecordedGesture> {
        if (obj == null) return emptyMap()
        val out = mutableMapOf<StemType, StemRecordedGesture>()
        for (stem in StemType.ORDERED) {
            val gObj = obj.optJSONObject(stem.id) ?: continue
            val dur = gObj.optLong("durationMs", 0L)
            val loopMode = runCatching {
                StemGestureLoopMode.valueOf(gObj.optString("loopMode", StemGestureLoopMode.PING_PONG.name))
            }.getOrDefault(StemGestureLoopMode.PING_PONG)
            val speed = gObj.optDouble("speed", 1.0).toFloat().coerceIn(0.25f, 2.5f)
            val kArr = gObj.optJSONArray("frames") ?: continue
            val frames = buildList {
                for (i in 0 until kArr.length()) {
                    val f = kArr.optJSONArray(i) ?: continue
                    if (f.length() < 4) continue
                    add(
                        StemPathKeyframe(
                            timeMs = f.optLong(0, 0L).coerceAtLeast(0L),
                            x = f.optDouble(1, 0.0).toFloat().coerceIn(-1f, 1f),
                            y = f.optDouble(2, 0.0).toFloat().coerceIn(0f, 1f),
                            z = f.optDouble(3, 0.0).toFloat().coerceIn(-1f, 1f)
                        )
                    )
                }
            }
            val gesture = StemRecordedGesture(
                keyframes = frames,
                durationMs = dur,
                loopMode = loopMode,
                speedMultiplier = speed
            )
            if (gesture.isValid()) {
                out[stem] = gesture
            }
        }
        return out
    }

    companion object {
        private const val PREFS_NAME = "myplayer_stem_3d_gestures"
        private const val KEY_ACTIVE_STATE = "active_manual_3d_state"
        private const val KEY_PRESETS = "saved_manual_3d_presets"
        private const val MAX_PRESETS = 20
    }
}
