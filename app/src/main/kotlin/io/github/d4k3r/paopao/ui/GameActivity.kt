package io.github.d4k3r.paopao.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
import android.widget.Button
import android.widget.ImageView
import android.widget.Switch
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import io.github.d4k3r.paopao.R
import io.github.d4k3r.paopao.game.Game
import io.github.d4k3r.paopao.game.Game.Phase
import io.github.d4k3r.paopao.game.Shift
import io.github.d4k3r.paopao.game.findMove
import io.github.d4k3r.paopao.ui.Sounds.Effect
import java.text.NumberFormat
import java.util.Locale

/**
 * The only screen: the board with a panel on each side, and a menu on top of it for everything
 * that is not playing (start, pause, a finished level, the end of the game).
 */
class GameActivity : Activity() {

    private lateinit var store: GameStore
    private lateinit var table: View
    private lateinit var boardView: BoardView
    private lateinit var levelView: TextView
    private lateinit var shiftView: ImageView
    private lateinit var shufflesView: TextView
    private lateinit var clockView: TextView
    private lateinit var scoreView: TextView
    private lateinit var noticeView: View
    private lateinit var menu: View

    private var sounds: Sounds? = null
    internal var game: Game? = null
        private set
    private var playing = false
    private var clockSyncedAt = 0L

    /** The texts are Russian whatever the language of the phone is, so the numbers are too. */
    private val numbers = NumberFormat.getIntegerInstance(Locale.forLanguageTag("ru"))

    private val handler = Handler(Looper.getMainLooper())
    private val tick = Runnable { syncClock() }
    private val settle = Runnable { settle() }
    private val reshuffle = Runnable { reshuffle() }
    private val letScreenSleep = Runnable { window.clearFlags(FLAG_KEEP_SCREEN_ON) }

    // While playing, "back" pauses. In the menu it is left to the system and closes the app.
    private val pauseOnBack = if (Build.VERSION.SDK_INT >= 33) OnBackInvokedCallback(::pause) else null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_game)
        table = findViewById(R.id.table)
        boardView = findViewById(R.id.board)
        levelView = findViewById(R.id.level)
        shiftView = findViewById(R.id.shift)
        shufflesView = findViewById(R.id.shuffles)
        clockView = findViewById(R.id.clock)
        scoreView = findViewById(R.id.score)
        noticeView = findViewById(R.id.notice)
        menu = findViewById(R.id.menu)
        store = GameStore(this)
        volumeControlStream = AudioManager.STREAM_MUSIC
        useWholeScreen()

        boardView.onTileTapped = ::onTileTapped
        findViewById<View>(R.id.pause).setOnClickListener { pause() }
        findViewById<View>(R.id.hint).setOnClickListener { showHint() }
        findViewById<Switch>(R.id.sound).apply {
            isChecked = store.soundOn
            setOnCheckedChangeListener { _, checked -> store.soundOn = checked }
        }
        findViewById<Switch>(R.id.dark_tiles).apply {
            isChecked = store.darkTiles
            setOnCheckedChangeListener { _, checked ->
                store.darkTiles = checked
                showBoard()
            }
        }

        game = store.game
        showBoard()
        showStartMenu()
    }

    override fun onStart() {
        super.onStart()
        sounds = Sounds(this)
    }

    override fun onPause() {
        super.onPause()
        if (playing) pause()
        store.game = game?.takeUnless { it.isOver }
    }

    override fun onStop() {
        super.onStop()
        sounds?.release()
        sounds = null
    }

    /** Android 13 and newer use [pauseOnBack] instead. */
    @SuppressLint("GestureBackNavigation")
    @Deprecated("Only Android 12 and older call this")
    override fun onBackPressed() {
        @Suppress("DEPRECATION")
        if (playing) pause() else super.onBackPressed()
    }

    // region Playing

    private fun startNewGame() {
        game?.let { recordScore(it) }
        startLevel(Game.start())
    }

    private fun startLevel(game: Game) {
        this.game = game
        store.game = game
        showBoard()
        play()
    }

    private fun play() {
        val game = game ?: return
        menu.visibility = View.GONE
        table.visibility = View.VISIBLE
        playing = true
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, checkNotNull(pauseOnBack),
            )
        }
        keepScreenOn()
        if (game.phase == Phase.PLAYING) startClock() else settle()
    }

    private fun stopPlaying() {
        syncClock()
        playing = false
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.unregisterOnBackInvokedCallback(checkNotNull(pauseOnBack))
        }
        handler.removeCallbacksAndMessages(null)
        letScreenSleep.run()
        noticeView.visibility = View.GONE
        boardView.animate().cancel()
        boardView.alpha = 1f
    }

    private fun onTileTapped(cell: Int) {
        val game = game ?: return
        if (!playing) return
        keepScreenOn()
        syncClock()
        if (game.phase != Phase.PLAYING) return

        val selected = boardView.selected
        if (selected == null) {
            select(cell, Effect.SELECT)
            return
        }
        if (selected == cell) {
            boardView.selected = null
            play(Effect.DESELECT)
            return
        }

        val before = game.board.copyCells()
        val removal = game.remove(selected, cell)
        if (removal == null) {
            // Go on with the tile just tapped, that is nearly always what the player wants.
            select(cell, if (before[selected] == before[cell]) Effect.WRONG else Effect.SELECT)
            return
        }
        play(Effect.MATCH)
        val duration = boardView.animateRemoval(before, selected, cell, removal)
        updatePanels()
        if (game.phase != Phase.PLAYING) {
            handler.removeCallbacks(tick)
            handler.postDelayed(settle, duration)
        }
    }

    private fun select(cell: Int, effect: Effect) {
        val hint = boardView.hint
        if (hint != null && cell !in hint) boardView.hint = null
        boardView.selected = cell
        play(effect)
    }

    private fun showHint() {
        val game = game ?: return
        if (!playing || game.phase != Phase.PLAYING) return
        keepScreenOn()
        val hint = game.board.findMove(preferred = boardView.selected) ?: return
        if (boardView.selected?.let { it in hint } == false) boardView.selected = null
        boardView.hint = hint
    }

    /** Continues after a pair was removed and nothing is left to do on the board. */
    private fun settle() {
        val game = game ?: return
        when (game.phase) {
            Phase.PLAYING -> Unit
            Phase.LEVEL_CLEARED -> showLevelCleared(game)
            Phase.NO_MOVES -> if (game.shuffles == 0) {
                game.reshuffle()
                showResult(game)
            } else {
                play(Effect.STUCK)
                noticeView.visibility = View.VISIBLE
                handler.postDelayed(reshuffle, NOTICE_MS)
            }
            Phase.WON, Phase.TIME_UP, Phase.STUCK -> showResult(game)
        }
    }

    private fun reshuffle() {
        boardView.animate().alpha(0f).setDuration(FADE_MS).withEndAction {
            game?.reshuffle()
            noticeView.visibility = View.GONE
            updatePanels()
            boardView.selected = null
            boardView.animate().alpha(1f).setDuration(FADE_MS)
            startClock()
        }
    }

    // endregion
    // region Clock

    private fun startClock() {
        clockSyncedAt = SystemClock.elapsedRealtime()
        syncClock()
    }

    /** Passes the time since the last call to the game and waits for the next full second. */
    private fun syncClock() {
        val game = game ?: return
        if (!playing || game.phase != Phase.PLAYING) return
        val now = SystemClock.elapsedRealtime()
        game.advanceClock(now - clockSyncedAt)
        clockSyncedAt = now
        updateClock(game)
        handler.removeCallbacks(tick)
        if (game.phase == Phase.PLAYING) {
            handler.postDelayed(tick, (game.timeLeftMs - 1) % 1000 + 1)
        } else {
            handler.post(settle)
        }
    }

    // endregion
    // region Menu

    private fun pause() {
        stopPlaying()
        // The time may have run out at this very moment.
        val finished = game?.takeIf { it.isOver }
        if (finished != null) showResult(finished) else showStartMenu()
    }

    private fun showStartMenu() {
        val game = game?.takeUnless { it.isOver }
        val record = store.record
        if (game == null) {
            showMenu(
                title = getString(R.string.app_name),
                message = lines(
                    getString(R.string.how_to_play),
                    if (record > 0) getString(R.string.record, number(record)) else null,
                ),
                primary = R.string.play to ::startNewGame,
            )
        } else {
            showMenu(
                title = getString(R.string.pause),
                message = lines(
                    getString(R.string.game_in_progress, game.level, number(game.score)),
                    if (record > 0) getString(R.string.record, number(record)) else null,
                ),
                primary = R.string.resume to ::play,
                secondary = R.string.new_game to { confirmStartingOver(game) },
            )
        }
        // The clock stands still in the menu, so the board must not be readable.
        table.visibility = View.INVISIBLE
        findViewById<View>(R.id.settings).visibility = View.VISIBLE
    }

    private fun confirmStartingOver(game: Game) = showMenu(
        title = getString(R.string.start_over),
        message = getString(R.string.start_over_message, game.level, number(game.score)),
        // "Back" comes first: it appears under the finger that has just pressed "New game".
        primary = R.string.back to ::showStartMenu,
        secondary = R.string.start_over_confirm to ::startNewGame,
    )

    private fun showLevelCleared(game: Game) {
        play(Effect.LEVEL_UP)
        stopPlaying()
        val next = Shift.entries[game.level]
        showMenu(
            title = getString(R.string.level_cleared, game.level),
            message = getString(
                R.string.level_cleared_message,
                number(game.timeBonus), game.shuffles, game.level + 1, getString(describe(next)),
            ),
            primary = R.string.next_level to {
                game.nextLevel()
                startLevel(game)
            },
        )
    }

    private fun showResult(game: Game) {
        play(if (game.phase == Phase.WON) Effect.LEVEL_UP else Effect.WRONG)
        stopPlaying()
        updatePanels()                              // the final bonus
        val isRecord = recordScore(game)
        showMenu(
            title = getString(
                when (game.phase) {
                    Phase.WON -> R.string.won
                    Phase.TIME_UP -> R.string.time_up
                    else -> R.string.stuck
                },
            ),
            message = lines(
                if (game.timeBonus > 0) getString(R.string.time_bonus, number(game.timeBonus)) else null,
                if (game.shuffleBonus > 0) getString(R.string.shuffle_bonus, number(game.shuffleBonus)) else null,
                getString(R.string.final_score, number(game.score)),
                if (isRecord) getString(R.string.new_record) else getString(R.string.record, number(store.record)),
            ),
            primary = R.string.new_game to ::startNewGame,
        )
    }

    private fun showMenu(
        title: String,
        message: String,
        primary: Pair<Int, () -> Unit>,
        secondary: Pair<Int, () -> Unit>? = null,
    ) {
        findViewById<TextView>(R.id.menu_title).text = title
        findViewById<TextView>(R.id.menu_message).text = message
        bind(findViewById(R.id.menu_primary), primary)
        bind(findViewById(R.id.menu_secondary), secondary)
        findViewById<View>(R.id.settings).visibility = View.GONE
        menu.visibility = View.VISIBLE
    }

    private fun bind(button: Button, action: Pair<Int, () -> Unit>?) {
        button.visibility = if (action == null) View.GONE else View.VISIBLE
        if (action == null) return
        button.setText(action.first)
        button.setOnClickListener { action.second() }
    }

    /** Remembers a score that beats the best one so far. */
    private fun recordScore(game: Game): Boolean {
        val isRecord = game.score > store.record
        if (isRecord) store.record = game.score
        return isRecord
    }

    // endregion
    // region Showing the state of the game

    private fun showBoard() {
        val game = game ?: return
        val dark = store.darkTiles
        boardView.show(
            game.board,
            if (dark) TileColours.DARK else TileColours.ORIGINAL[game.tileColour],
            if (dark) null else loadPicture(game.level),
        )
        updatePanels()
    }

    private fun updatePanels() {
        val game = game ?: return
        levelView.text = number(game.level)
        shufflesView.text = number(game.shuffles)
        scoreView.text = number(game.score)
        shiftView.contentDescription = getString(describe(game.shift))
        shiftView.setImageResource(
            when (game.shift) {
                Shift.NONE -> 0
                Shift.APART -> R.drawable.ic_shift_apart
                Shift.TOGETHER -> R.drawable.ic_shift_together
                else -> R.drawable.ic_shift_line
            },
        )
        shiftView.rotation = when (game.shift) {
            Shift.RIGHT -> 90f
            Shift.DOWN -> 180f
            Shift.LEFT -> 270f
            else -> 0f
        }
        updateClock(game)
    }

    private fun updateClock(game: Game) {
        val seconds = game.secondsLeft
        clockView.text = getString(R.string.clock, seconds / 60, seconds % 60)
        clockView.setTextColor(getColor(if (seconds <= ALARM_SECONDS) R.color.text_alarm else R.color.text))
    }

    private fun loadPicture(level: Int): Bitmap {
        val resource = PICTURES[level - 1]
        val options = BitmapFactory.Options().apply {
            inScaled = false
            inPreferredConfig = Bitmap.Config.HARDWARE
        }
        return BitmapFactory.decodeResource(resources, resource, options)
    }

    private fun describe(shift: Shift): Int = when (shift) {
        Shift.NONE -> R.string.shift_none
        Shift.UP -> R.string.shift_up
        Shift.DOWN -> R.string.shift_down
        Shift.LEFT -> R.string.shift_left
        Shift.RIGHT -> R.string.shift_right
        Shift.APART -> R.string.shift_apart
        Shift.TOGETHER -> R.string.shift_together
    }

    private fun play(effect: Effect) {
        if (store.soundOn) sounds?.play(effect)
    }

    private fun number(value: Int): String = numbers.format(value)

    private fun lines(vararg lines: String?) = lines.filterNotNull().joinToString("\n")

    // endregion
    // region Window

    /** Stays on while the player is thinking, but not on a phone that was put down. */
    private fun keepScreenOn() {
        window.addFlags(FLAG_KEEP_SCREEN_ON)
        handler.removeCallbacks(letScreenSleep)
        handler.postDelayed(letScreenSleep, SCREEN_ON_MS)
    }

    private fun useWholeScreen() {
        // Nothing here is worth 120 frames a second.
        window.attributes = window.attributes.apply { preferredRefreshRate = 60f }
        window.setDecorFitsSystemWindows(false)
        window.insetsController?.apply {
            hide(WindowInsets.Type.systemBars())
            systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        table.setOnApplyWindowInsetsListener { view, insets ->
            val camera = insets.getInsets(WindowInsets.Type.displayCutout())
            view.setPadding(camera.left, camera.top, camera.right, camera.bottom)
            insets
        }
    }

    // endregion

    private companion object {
        const val NOTICE_MS = 1_100L
        const val FADE_MS = 180L
        const val SCREEN_ON_MS = 120_000L
        const val ALARM_SECONDS = 60

        val PICTURES = intArrayOf(
            R.drawable.level_1, R.drawable.level_2, R.drawable.level_3, R.drawable.level_4,
            R.drawable.level_5, R.drawable.level_6, R.drawable.level_7,
        )
    }
}
