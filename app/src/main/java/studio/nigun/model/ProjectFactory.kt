package studio.nigun.model

import studio.nigun.audio.MasterParam
import studio.nigun.audio.TrackParam
import studio.nigun.composer.Composer
import studio.nigun.composer.Composition
import studio.nigun.composer.Role
import studio.nigun.instruments.Preset
import studio.nigun.instruments.Presets

object ProjectFactory {
    fun empty(name: String, hebrew: Boolean): Project {
        val now = System.currentTimeMillis()
        var p = Project(id = newId(), name = name, createdAt = now, modifiedAt = now, tempo = 110f, loopEnd = PPQ * 16L)
        p = addTrack(p, Presets.defaultInstrument, hebrew).first
        p = addTrack(p, Presets.defaultDrums, hebrew).first
        return p
    }

    fun trackFromPreset(p: Project, preset: Preset, hebrew: Boolean, name: String? = null): Track? {
        val slot = p.freeSlot() ?: return null
        return Track(
            id = newId(), name = name ?: preset.name(hebrew), type = preset.trackType, slot = slot,
            color = p.tracks.size % TRACK_COLOR_COUNT, presetId = preset.id, params = preset.toParamMap(),
        )
    }

    fun addTrack(p: Project, preset: Preset, hebrew: Boolean): Pair<Project, Track?> {
        val t = trackFromPreset(p, preset, hebrew) ?: return p to null
        return p.copy(tracks = p.tracks + t) to t
    }

    fun audioTrack(p: Project, name: String): Track? {
        val slot = p.freeSlot() ?: return null
        val params = TrackParam.entries.associate { it.name to it.def } + (TrackParam.KIND.name to 0f) + (TrackParam.AMP_S.name to 0f)
        return Track(id = newId(), name = name, type = TrackType.AUDIO, slot = slot, color = p.tracks.size % TRACK_COLOR_COUNT, params = params)
    }

    /** Applies a preset to an existing track, keeping its mix settings and clips. */
    fun applyPreset(t: Track, preset: Preset): Track {
        val keep = listOf(TrackParam.VOLUME_DB, TrackParam.PAN, TrackParam.MUTE, TrackParam.SOLO, TrackParam.SEND_A, TrackParam.SEND_B)
        val params = preset.toParamMap().toMutableMap()
        keep.forEach { k -> t.params[k.name]?.let { params[k.name] = it } }
        return t.copy(presetId = preset.id, params = params, type = if (t.type == TrackType.AUDIO) t.type else preset.trackType)
    }

    private val roleNames = mapOf(
        Role.CHORDS to ("Chords" to "אקורדים"), Role.BASS to ("Bass" to "בס"), Role.DRUMS to ("Drums" to "תופים"),
        Role.MELODY to ("Melody" to "מלודיה"), Role.PAD to ("Pad" to "פד"),
    )
    private val roleMix = mapOf(
        Role.CHORDS to mapOf(TrackParam.VOLUME_DB to -6f, TrackParam.PAN to -0.15f, TrackParam.SEND_A to 0.18f),
        Role.BASS to mapOf(TrackParam.VOLUME_DB to -4f),
        Role.DRUMS to mapOf(TrackParam.VOLUME_DB to -3f, TrackParam.SEND_A to 0.06f),
        Role.MELODY to mapOf(TrackParam.VOLUME_DB to -5f, TrackParam.PAN to 0.12f, TrackParam.SEND_A to 0.22f, TrackParam.SEND_B to 0.12f),
        Role.PAD to mapOf(TrackParam.VOLUME_DB to -13f, TrackParam.SEND_A to 0.3f),
    )

    /** Builds a fresh project (or appends tracks) from a composition. Every part is a normal MIDI clip. */
    fun fromComposition(base: Project, c: Composition, hebrew: Boolean, replaceTracks: Boolean): Project {
        val meta = c.meta
        val barTicks = base.copy(timeSigNum = 4, timeSigDen = 4).barTicks
        var p = base.copy(
            tempo = meta.settings.tempo.toFloat(), timeSigNum = 4, timeSigDen = 4, keyRoot = meta.keyRoot, scale = meta.scale,
            composer = meta, tracks = if (replaceTracks) emptyList() else base.tracks,
        )
        val totalBars = meta.sections.sumOf { it.bars }
        for (role in Role.entries) {
            val sections = c.parts[role] ?: continue
            val preset = Presets.byId(c.presets[role]) ?: continue
            val (en, he) = roleNames[role]!!
            var t = trackFromPreset(p, preset, hebrew, (if (hebrew) he else en) + " · " + preset.name(hebrew)) ?: break
            roleMix[role]?.forEach { (k, v) -> t = t.withParam(k, v) }
            val clips = meta.sections.mapIndexed { i, sec ->
                Clip(id = newId(), kind = ClipKind.MIDI, start = sec.startBar * barTicks, length = sec.bars * barTicks,
                    name = sec.name, notes = sections[i], role = role.key)
            }.filter { it.notes.isNotEmpty() }
            p = p.copy(tracks = p.tracks + t.copy(clips = clips))
        }
        return p.copy(loopEnabled = true, loopStart = 0, loopEnd = totalBars * barTicks)
    }

    /** Replaces the notes of one role's clips (variation button). */
    fun applyVariation(p: Project, role: Role, notesPerSection: List<List<Note>>): Project {
        val meta = p.composer ?: return p
        return p.copy(tracks = p.tracks.map { t ->
            if (t.clips.none { it.role == role.key }) t else t.copy(clips = t.clips.map { clip ->
                if (clip.role != role.key) clip else {
                    val idx = meta.sections.indexOfFirst { it.startBar * p.barTicks == clip.start }
                    if (idx >= 0) clip.copy(notes = notesPerSection[idx]) else clip
                }
            })
        })
    }

}
