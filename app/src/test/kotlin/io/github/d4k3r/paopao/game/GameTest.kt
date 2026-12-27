package io.github.d4k3r.paopao.game

import io.github.d4k3r.paopao.game.Game.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GameTest {

    @Test
    fun `a new game starts like the original`() {
        val game = Game.start(Random(1))
        assertEquals(1, game.level)
        assertEquals(0, game.score)
        assertEquals(10, game.shuffles)
        assertEquals(600, game.secondsLeft)
        assertEquals(Phase.PLAYING, game.phase)
        assertNotNull(game.board.findMove())
    }

    @Test
    fun `a pair is worth twenty points`() {
        val game = game("aabb")
        assertNotNull(game.remove(cell(1), cell(2)))
        assertEquals(20, game.score)
        assertEquals(0, game.board[cell(1)])
        assertEquals(Phase.PLAYING, game.phase)
    }

    @Test
    fun `different tiles and blocked tiles stay`() {
        val game = game("abab" + ".".repeat(12) + "cdcd")
        assertNull(game.remove(cell(1), cell(2)))
        assertNull("the same tile twice", game.remove(cell(1), cell(1)))
        assertNull("an empty cell", game.remove(cell(8), cell(9)))
        assertEquals(0, game.score)
        assertEquals("abab" + ".".repeat(12) + "cdcd", game.board.encode().trimEnd('.'))
    }

    @Test
    fun `finishing a level pays for the time left and adds a reshuffle`() {
        val game = game("aa", score = 100, timeLeftMs = 90_500)
        game.remove(cell(1), cell(2))
        assertEquals(Phase.LEVEL_CLEARED, game.phase)
        assertEquals(91, game.timeBonus)
        assertEquals(100 + 20 + 91, game.score)
        assertEquals(11, game.shuffles)

        game.nextLevel()
        assertEquals(2, game.level)
        assertEquals(Shift.UP, game.shift)
        assertEquals(600, game.secondsLeft)
        assertEquals(Phase.PLAYING, game.phase)
        assertEquals("the bonus is paid once", 100 + 20 + 91, game.score)
    }

    @Test
    fun `finishing the last level also pays for the reshuffles`() {
        val game = game("aa", level = 7, shuffles = 3, timeLeftMs = 60_000)
        game.remove(cell(1), cell(2))
        assertEquals(Phase.WON, game.phase)
        assertTrue(game.isOver)
        assertEquals(60, game.timeBonus)
        assertEquals(4 * 50, game.shuffleBonus)
        assertEquals(20 + 60 + 200, game.score)
    }

    @Test
    fun `running out of time ends the game and pays for the reshuffles`() {
        val game = game("aabb", score = 40, shuffles = 2, timeLeftMs = 1_000)
        game.advanceClock(999)
        assertEquals(Phase.PLAYING, game.phase)
        assertEquals(1, game.secondsLeft)
        game.advanceClock(5)
        assertEquals(Phase.TIME_UP, game.phase)
        assertEquals(0, game.secondsLeft)
        assertEquals(40 + 100, game.score)
        assertNull("no moves after the end", game.remove(cell(1), cell(2)))
        game.advanceClock(1_000)
        assertEquals("the bonus is paid once", 40 + 100, game.score)
    }

    @Test
    fun `a dead end costs one reshuffle`() {
        val game = deadEnd(shuffles = 1)
        assertEquals(Phase.NO_MOVES, game.phase)
        val left = game.timeLeftMs
        game.advanceClock(5_000)
        assertEquals("the clock waits", left, game.timeLeftMs)

        game.reshuffle()
        assertEquals(Phase.PLAYING, game.phase)
        assertEquals(0, game.shuffles)
        assertNotNull(game.board.findMove())
    }

    @Test
    fun `a dead end without reshuffles ends the game`() {
        val game = deadEnd(shuffles = 0)
        game.reshuffle()
        assertEquals(Phase.STUCK, game.phase)
        assertTrue(game.isOver)
        assertEquals("no bonus in the original either", 20, game.score)
    }

    @Test
    fun `the tile colour changes with every level`() {
        repeat(50) { seed ->
            val game = game("aa", random = Random(seed))
            val before = game.tileColour
            game.remove(cell(1), cell(2))
            game.nextLevel()
            assertNotEquals(before, game.tileColour)
            assertTrue(game.tileColour in 0 until Game.TILE_COLOURS)
        }
    }

    @Test
    fun `every kind of position can be saved and restored`() {
        val positions = listOf(
            Game.start(Random(4)),
            game("aabb", level = 5, score = 1234, shuffles = 7, timeLeftMs = 12_345),
            deadEnd(shuffles = 2),
            game("aa").apply { remove(cell(1), cell(2)) },
            game("aa", level = 7).apply { remove(cell(1), cell(2)) },
            game("aabb").apply { advanceClock(Game.LEVEL_MS) },
        )
        for (game in positions) {
            val copy = checkNotNull(Game.restore(game.save()))
            assertEquals(game.save(), copy.save())
            assertEquals(game.phase, copy.phase)
            assertEquals(game.timeBonus, copy.timeBonus)
            assertEquals(game.shuffleBonus, copy.shuffleBonus)
        }
    }

    @Test
    fun `damaged saves are ignored`() {
        val good = Game.start(Random(4)).save()
        assertNotNull(Game.restore(good))
        for (bad in listOf("", "1", good.drop(1), good.dropLast(1), "2" + good.drop(1), good.replaceFirst("1 1 ", "1 8 "))) {
            assertNull(bad, Game.restore(bad))
        }
    }

    @Test
    fun `whole games can be played to the end`() {
        val endings = mutableMapOf<Phase, Int>()
        repeat(40) { seed ->
            val game = Game.start(Random(seed))
            var pairs = 0
            var bonus = 0
            var dealt = 1
            while (!game.isOver) {
                when (game.phase) {
                    Phase.PLAYING -> {
                        val move = checkNotNull(game.board.findMove()) { "no move while playing" }
                        checkNotNull(game.remove(move.from, move.to))
                        pairs++
                        game.advanceClock(1_000)
                    }
                    Phase.NO_MOVES -> game.reshuffle()
                    Phase.LEVEL_CLEARED -> {
                        bonus += game.timeBonus
                        game.nextLevel()
                        dealt++
                    }
                    else -> error("unexpected ${game.phase}")
                }
            }
            // The clock is never short here, so a game is either won or runs out of reshuffles.
            endings.merge(game.phase, 1, Int::plus)
            assertEquals(dealt, game.level)
            if (game.phase == Phase.WON) assertEquals(72 * Game.LEVELS, pairs)
            assertEquals(pairs * 20 + bonus + game.timeBonus + game.shuffleBonus, game.score)
            assertFalse(game.shuffles < 0)
        }
        assertEquals("$endings", setOf(Phase.WON, Phase.STUCK), endings.keys)
    }

    /** Four tiles in a square, equal ones on the diagonals: no line with two turns exists. */
    private fun deadEnd(shuffles: Int): Game {
        val top = "ab".padEnd(16, '.')
        val bottom = "ba".padEnd(16, '.')
        val game = game("$top$bottom" + "cc", shuffles = shuffles)
        checkNotNull(game.remove(Board.cell(1, 3), Board.cell(2, 3)))
        return game
    }

    private fun cell(column: Int) = Board.cell(column, 1)

    private fun game(
        tiles: String,
        level: Int = 1,
        score: Int = 0,
        shuffles: Int = 10,
        timeLeftMs: Long = Game.LEVEL_MS,
        random: Random = Random(1),
    ): Game {
        val board = tiles.padEnd(Board.COLUMNS * Board.ROWS, '.')
        return checkNotNull(Game.restore("1 $level $score $shuffles $timeLeftMs 0 PLAYING $board", random))
    }
}
