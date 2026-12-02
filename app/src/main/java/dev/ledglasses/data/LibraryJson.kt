package dev.ledglasses.data

import dev.ledglasses.protocol.Sprite
import org.json.JSONArray
import org.json.JSONObject

/** Serialización a JSON con org.json (incluido en Android, sin dependencias extra). */
internal object LibraryJson {
    const val VERSION = 1

    fun encode(s: LibraryState): String = JSONObject().apply {
        put("version", VERSION)
        put("sprites", JSONArray(s.sprites.map {
            JSONObject().put("id", it.id).put("name", it.name).put("pixels", it.sprite.toDigits())
        }))
        put("animations", JSONArray(s.animations.map { a ->
            JSONObject().put("id", a.id).put("name", a.name).put("loop", a.loop).put("frames", JSONArray(a.frames.map {
                JSONObject().put("sprite", it.spriteId).put("ms", it.durationMs)
            }))
        }))
        put("playlist", JSONArray(s.playlist.map { e ->
            when (e) {
                is PlaylistEntry.UserSprite -> JSONObject().put("type", "sprite").put("id", e.id)
                is PlaylistEntry.UserAnimation -> JSONObject().put("type", "animation").put("id", e.id)
                is PlaylistEntry.FactoryImage -> JSONObject().put("type", "factoryImage").put("index", e.index)
                is PlaylistEntry.FactoryAnimation -> JSONObject().put("type", "factoryAnimation").put("index", e.index)
            }
        }))
        put("importedPacks", JSONArray(s.importedPacks.toList()))
        val st = s.settings
        put("settings", JSONObject().apply {
            put("simulated", st.simulated)
            put("deviceAddress", st.deviceAddress ?: JSONObject.NULL)
            put("deviceName", st.deviceName ?: JSONObject.NULL)
            put("brightness", st.brightness)
            put("autoCycle", st.autoCycle)
            put("cycleSeconds", st.cycleSeconds)
            put("chunkDelayMs", st.chunkDelayMs)
            put("smoothAnimations", st.smoothAnimations)
        })
    }.toString(2)

    fun decode(text: String): LibraryState {
        val o = JSONObject(text)
        val sprites = o.optJSONArray("sprites").objects().mapNotNull {
            runCatching { SpriteItem(it.getString("id"), it.getString("name"), Sprite.fromDigits(it.getString("pixels"))) }.getOrNull()
        }
        val animations = o.optJSONArray("animations").objects().map { a ->
            Animation(a.getString("id"), a.getString("name"), a.optJSONArray("frames").objects().map {
                Frame(it.getString("sprite"), it.getInt("ms"))
            }, a.optBoolean("loop", true))
        }
        val playlist = o.optJSONArray("playlist").objects().mapNotNull {
            when (it.optString("type")) {
                "sprite" -> PlaylistEntry.UserSprite(it.getString("id"))
                "animation" -> PlaylistEntry.UserAnimation(it.getString("id"))
                "factoryImage" -> PlaylistEntry.FactoryImage(it.getInt("index"))
                "factoryAnimation" -> PlaylistEntry.FactoryAnimation(it.getInt("index"))
                else -> null
            }
        }
        val d = Settings()
        val st = o.optJSONObject("settings")
        val settings = if (st == null) d else Settings(
            simulated = st.optBoolean("simulated", d.simulated),
            deviceAddress = st.optStringOrNull("deviceAddress"),
            deviceName = st.optStringOrNull("deviceName"),
            brightness = st.optInt("brightness", d.brightness),
            autoCycle = st.optBoolean("autoCycle", d.autoCycle),
            cycleSeconds = st.optInt("cycleSeconds", d.cycleSeconds),
            chunkDelayMs = st.optInt("chunkDelayMs", d.chunkDelayMs),
            smoothAnimations = st.optBoolean("smoothAnimations", d.smoothAnimations),
        )
        val packs = o.optJSONArray("importedPacks")?.let { arr -> (0 until arr.length()).map { arr.getString(it) }.toSet() }.orEmpty()
        return LibraryState(sprites, animations, playlist, settings, packs)
    }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }
}
