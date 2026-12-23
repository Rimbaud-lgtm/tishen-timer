package app.local.narutosubstitutiontimer

import android.content.Context
import android.content.SharedPreferences
import app.local.narutosubstitutiontimer.domain.overlay.NormalizedOverlayPosition
import app.local.narutosubstitutiontimer.engine.Side

enum class ShownSides { BOTH, LEFT, RIGHT;
    fun includes(side: Side) = this == BOTH || name == side.name
}

/** The few choices the player can make. Nothing here is needed for recognition to work. */
class Settings(context: Context) {
    val store: SharedPreferences = context.getSharedPreferences("timer", Context.MODE_PRIVATE)

    var shown: ShownSides
        get() = ShownSides.entries.firstOrNull { it.name == store.getString(SHOWN, null) } ?: ShownSides.BOTH
        set(value) = store.edit { putString(SHOWN, value.name) }

    var cooldownSeconds: Int
        get() = store.getInt(COOLDOWN, 15).coerceIn(COOLDOWN_RANGE)
        set(value) = store.edit { putInt(COOLDOWN, value.coerceIn(COOLDOWN_RANGE)) }

    var locked: Boolean
        get() = store.getBoolean(LOCKED, false)
        set(value) = store.edit { putBoolean(LOCKED, value) }

    /** Landscape position of one side's countdown. Defaults to just under that side's beans. */
    fun position(side: Side): NormalizedOverlayPosition = NormalizedOverlayPosition(
        store.getFloat(side.name + X, if (side == Side.LEFT) .11f else .89f),
        store.getFloat(side.name + Y, .24f)
    )

    fun setPosition(side: Side, p: NormalizedOverlayPosition) = store.edit {
        putFloat(side.name + X, p.xFraction)
        putFloat(side.name + Y, p.yFraction)
    }

    fun isPosition(key: String) = Side.entries.any { key == it.name + X || key == it.name + Y }

    fun resetPositions() = store.edit { Side.entries.forEach { remove(it.name + X); remove(it.name + Y) } }

    private inline fun SharedPreferences.edit(change: SharedPreferences.Editor.() -> Unit) =
        edit().apply(change).apply()

    companion object {
        val COOLDOWN_RANGE = 5..20
        private const val SHOWN = "shown"
        private const val COOLDOWN = "cooldown"
        private const val LOCKED = "locked"
        private const val X = "_x"
        private const val Y = "_y"
    }
}
