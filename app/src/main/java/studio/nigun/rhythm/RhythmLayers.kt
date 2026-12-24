package studio.nigun.rhythm

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * The player's ornament-layer switches, per rhythm (layer id -> on / off; a layer not listed plays
 * its default for the variation). Shared by the step sequencer (RhythmPreview / RhythmOps take the
 * resolved part) and the band (StyleLibrary.current rebuilds the style's drums with them).
 */
object RhythmLayers {
    private val _state = MutableStateFlow<Map<String, Map<String, Boolean>>>(emptyMap())
    val state: StateFlow<Map<String, Map<String, Boolean>>> = _state
    /** called after every change with the encoded switches (the app stores them in its prefs) */
    @Volatile var onChange: (String) -> Unit = {}

    fun overrides(rhythmId: String?): Map<String, Boolean> = rhythmId?.let { _state.value[it] }.orEmpty()

    /** [on] null = back to the variation's default. */
    fun set(rhythmId: String, layerId: String, on: Boolean?) {
        val m = _state.value.toMutableMap()
        val cur = m[rhythmId].orEmpty().toMutableMap()
        if (on == null) cur.remove(layerId) else cur[layerId] = on
        if (cur.isEmpty()) m.remove(rhythmId) else m[rhythmId] = cur
        _state.value = m
        onChange(encode())
    }

    /** Adds the switches of a backup for the layers that have none here. */
    fun add(incoming: Map<String, Map<String, Boolean>>) {
        val cur = _state.value
        val m = (cur.keys + incoming.keys).associateWith { incoming[it].orEmpty() + cur[it].orEmpty() }.filterValues { it.isNotEmpty() }
        if (m == cur) return
        _state.value = m
        onChange(encode())
    }

    fun clear() { _state.value = emptyMap() }

    /** Is [layerId] playing in [part] of [r] with the current switches? */
    fun isOn(r: Rhythm, part: RhythmPart, layerId: String): Boolean = overrides(r.id)[layerId] ?: (layerId in part.layerIds)

    /** [part] as it plays with the current switches (exactly its skeleton plus the layers that are on). */
    fun resolve(r: Rhythm, part: RhythmPart): RhythmPart =
        if (r.layers.isEmpty() || part.kind != PartKind.MAIN) part else r.resolve(part, r.layersOn(part, overrides(r.id)))

    /** The rhythm with the current switches applied to its variations. */
    fun apply(r: Rhythm): Rhythm = r.withLayers(overrides(r.id))

    private val json = Json { ignoreUnknownKeys = true }
    private val ser = kotlinx.serialization.builtins.MapSerializer(String.serializer(),
        kotlinx.serialization.builtins.MapSerializer(String.serializer(), Boolean.serializer()))
    fun encode(): String = json.encodeToString(ser, _state.value)
    fun load(s: String?) {
        if (s.isNullOrBlank()) return
        runCatching { json.decodeFromString(ser, s) }.getOrNull()?.let { _state.value = it }
    }
}
