package io.github.d4k3r.paopao.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import io.github.d4k3r.paopao.R

/** The sound effects of the original. Plays over whatever music the player listens to. */
class Sounds(context: Context) {

    enum class Effect(val resource: Int) {
        SELECT(R.raw.select),
        DESELECT(R.raw.deselect),
        MATCH(R.raw.match),
        WRONG(R.raw.wrong),
        STUCK(R.raw.stuck),
        LEVEL_UP(R.raw.level_up),
    }

    private val pool = SoundPool.Builder()
        .setMaxStreams(2)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    private val ids = Effect.entries.associateWith { pool.load(context, it.resource, 1) }

    fun play(effect: Effect) {
        pool.play(ids.getValue(effect), 1f, 1f, 0, 0, 1f)
    }

    fun release() = pool.release()
}
