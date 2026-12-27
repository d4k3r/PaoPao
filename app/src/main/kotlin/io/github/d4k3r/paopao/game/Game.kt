package io.github.d4k3r.paopao.game

import kotlin.math.max
import kotlin.random.Random

/** One game: the board, the clock, the reshuffles and the score. Knows nothing about Android. */
class Game private constructor(
    private val random: Random,
    val board: Board,
    level: Int,
    score: Int,
    shuffles: Int,
    timeLeftMs: Long,
    tileColour: Int,
    phase: Phase,
) {
    enum class Phase { PLAYING, NO_MOVES, LEVEL_CLEARED, WON, TIME_UP, STUCK }

    /** The line to draw and where the other tiles moved from, see [Shift.apply]. */
    class Removal(val route: IntArray, val origins: IntArray?)

    var level = level
        private set
    var score = score
        private set
    var shuffles = shuffles
        private set
    var timeLeftMs = timeLeftMs
        private set
    var tileColour = tileColour
        private set
    var phase = phase
        private set

    val shift: Shift get() = Shift.entries[level - 1]
    val isOver: Boolean get() = phase == Phase.WON || phase == Phase.TIME_UP || phase == Phase.STUCK

    /** Whole seconds, rounded up: the clock shows 0 only when the time is really over. */
    val secondsLeft: Int get() = ((timeLeftMs + 999) / 1000).toInt()

    /** Points already added to [score] for the time left when a level was finished. */
    val timeBonus: Int
        get() = if (phase == Phase.LEVEL_CLEARED || phase == Phase.WON) secondsLeft else 0

    /** Points already added to [score] for unused reshuffles at the end of the game. */
    val shuffleBonus: Int
        get() = if (phase == Phase.WON || phase == Phase.TIME_UP) shuffles * SHUFFLE_POINTS else 0

    /** Removes two tiles if the rules allow it, then closes the gaps the way this level does. */
    fun remove(from: Int, to: Int): Removal? {
        if (phase != Phase.PLAYING) return null
        val move = board.findMove(from, to) ?: return null
        board[from] = 0
        board[to] = 0
        score += PAIR_POINTS
        val origins = shift.apply(board)
        when {
            board.isCleared -> finishLevel()
            board.findMove() == null -> phase = Phase.NO_MOVES
        }
        return Removal(move.route, origins)
    }

    /** Leaves [Phase.NO_MOVES]: spends a reshuffle, or ends the game if none are left. */
    fun reshuffle() {
        check(phase == Phase.NO_MOVES)
        if (shuffles == 0) {
            phase = Phase.STUCK
            return
        }
        shuffles--
        do board.shuffle(random) while (board.findMove() == null)
        phase = Phase.PLAYING
    }

    fun nextLevel() {
        check(phase == Phase.LEVEL_CLEARED)
        level++
        startLevel()
    }

    /** Runs the clock. It stands still in every phase but [Phase.PLAYING]. */
    fun advanceClock(elapsedMs: Long) {
        if (phase != Phase.PLAYING) return
        timeLeftMs = max(0, timeLeftMs - elapsedMs)
        if (timeLeftMs == 0L) {
            phase = Phase.TIME_UP
            score += shuffleBonus
        }
    }

    private fun finishLevel() {
        shuffles++
        phase = if (level == LEVELS) Phase.WON else Phase.LEVEL_CLEARED
        score += timeBonus + shuffleBonus
    }

    private fun startLevel() {
        do board.deal(random) while (board.findMove() == null)
        timeLeftMs = LEVEL_MS
        // Any colour but the one just played.
        tileColour = (tileColour + 1 + random.nextInt(TILE_COLOURS - 1)) % TILE_COLOURS
        phase = Phase.PLAYING
    }

    fun save(): String = listOf(
        SAVE_VERSION, level, score, shuffles, timeLeftMs, tileColour, phase.name, board.encode(),
    ).joinToString(SEPARATOR)

    companion object {
        val LEVELS = Shift.entries.size
        const val TILE_COLOURS = 6
        const val PAIR_POINTS = 20
        const val SHUFFLE_POINTS = 50
        const val LEVEL_MS = 600_000L
        private const val START_SHUFFLES = 10
        private const val SAVE_VERSION = 1
        private const val SEPARATOR = " "

        fun start(random: Random = Random.Default): Game = Game(
            random, Board(), level = 1, score = 0, shuffles = START_SHUFFLES,
            timeLeftMs = LEVEL_MS, tileColour = random.nextInt(TILE_COLOURS), Phase.PLAYING,
        ).apply { startLevel() }

        /** Reverses [save]; null when the text comes from another version or is damaged. */
        fun restore(text: String, random: Random = Random.Default): Game? {
            val fields = text.split(SEPARATOR)
            if (fields.size != 8 || fields[0] != SAVE_VERSION.toString()) return null
            return Game(
                random,
                board = Board.decode(fields[7]) ?: return null,
                level = fields[1].toIntOrNull()?.takeIf { it in 1..LEVELS } ?: return null,
                score = fields[2].toIntOrNull() ?: return null,
                shuffles = fields[3].toIntOrNull() ?: return null,
                timeLeftMs = fields[4].toLongOrNull() ?: return null,
                tileColour = fields[5].toIntOrNull()?.takeIf { it in 0 until TILE_COLOURS } ?: return null,
                phase = Phase.entries.firstOrNull { it.name == fields[6] } ?: return null,
            )
        }
    }
}
