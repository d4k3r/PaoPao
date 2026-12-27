package io.github.d4k3r.paopao.ui

import android.content.Context
import io.github.d4k3r.paopao.game.Game

/** Keeps the game in progress, the record and the settings between launches. */
class GameStore(context: Context) {

    private val preferences = context.getSharedPreferences("paopao", Context.MODE_PRIVATE)

    /** The unfinished game, if there is one. */
    var game: Game?
        get() = preferences.getString("game", null)?.let { Game.restore(it) }
        set(value) = preferences.edit().putString("game", value?.save()).apply()

    var record: Int
        get() = preferences.getInt("record", 0)
        set(value) = preferences.edit().putInt("record", value).apply()

    var soundOn: Boolean
        get() = preferences.getBoolean("sound", true)
        set(value) = preferences.edit().putBoolean("sound", value).apply()

    var darkTiles: Boolean
        get() = preferences.getBoolean("dark_tiles", false)
        set(value) = preferences.edit().putBoolean("dark_tiles", value).apply()
}
