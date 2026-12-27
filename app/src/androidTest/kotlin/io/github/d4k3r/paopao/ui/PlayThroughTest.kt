package io.github.d4k3r.paopao.ui

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import androidx.test.platform.app.InstrumentationRegistry
import io.github.d4k3r.paopao.R
import io.github.d4k3r.paopao.game.Board
import io.github.d4k3r.paopao.game.Game
import io.github.d4k3r.paopao.game.Game.Phase
import io.github.d4k3r.paopao.game.findMove
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Plays on the real screen by touching tiles. Clears the saved game, so run it on an emulator.
 */
class PlayThroughTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private lateinit var activity: GameActivity

    @Before
    fun clear() {
        context.getSharedPreferences("paopao", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun close() = onScreen { activity.finish() }

    @Test
    fun playsAllLevelsWithoutWaitingForAnimations() {
        // Plenty of reshuffles, so that luck does not decide whether the test sees level 7.
        open(Game.start().save().replaceFirst("1 1 0 10 ", "1 1 0 200 "))
        press(R.id.menu_primary)
        val levels = mutableSetOf<Int>()
        var pairs = 0
        while (true) {
            val game = onScreen { checkNotNull(activity.game) }
            when (onScreen { game.phase }) {
                Phase.PLAYING -> {
                    levels += onScreen { game.level }
                    val before = onScreen { game.score }
                    onScreen {
                        val move = checkNotNull(game.board.findMove())
                        touch(move.from)
                        touch(move.to)
                    }
                    pairs++
                    assertTrue("a touched pair must go", onScreen { game.score } >= before + 20)
                    SystemClock.sleep(15)
                }
                Phase.NO_MOVES -> waitUntil("reshuffle") { game.phase == Phase.PLAYING }
                Phase.LEVEL_CLEARED -> {
                    waitUntil("level menu") { shown(R.id.menu) }
                    press(R.id.menu_primary)
                }
                Phase.WON -> break
                else -> error("lost: ${onScreen { game.save() }}")
            }
        }
        waitUntil("result") { shown(R.id.menu) }
        assertEquals((1..Game.LEVELS).toSet(), levels)
        assertEquals(72 * Game.LEVELS, pairs)
        val score = onScreen { checkNotNull(activity.game).score }
        assertEquals(score, GameStore(context).record)
    }

    @Test
    fun aGameContinuesAfterTheAppWasClosed() {
        open(null)
        press(R.id.menu_primary)
        onScreen {
            val move = checkNotNull(activity.game?.board?.findMove())
            touch(move.from)
            touch(move.to)
        }
        onScreen { activity.finish() }
        waitUntil("closed") { activity.isDestroyed }
        val saved = checkNotNull(GameStore(context).game).save()

        open(null)
        assertEquals(saved, onScreen { checkNotNull(activity.game).save() })
        assertEquals(20, onScreen { checkNotNull(activity.game).score })
    }

    @Test
    fun aHintShowsAPairThatCanBeRemoved() {
        open(null)
        press(R.id.menu_primary)
        press(R.id.hint)
        onScreen {
            val board = activity.findViewById<BoardView>(R.id.board)
            val hint = checkNotNull(board.hint)
            touch(hint.from)
            touch(hint.to)
            assertEquals(20, activity.game?.score)
            assertNull("the hint is used up", board.hint)
        }
    }

    @Test
    fun aWrongPairKeepsTheSecondTileAndHidesTheHint() {
        val gaps = ".".repeat(125)
        open("1 1 0 10 600000 0 PLAYING aa..............bcb$gaps")
        press(R.id.menu_primary)
        press(R.id.hint)
        onScreen {
            val board = activity.findViewById<BoardView>(R.id.board)
            val a = Board.cell(1, 1)
            val c = Board.cell(2, 2)
            touch(a)
            assertEquals("the hint stays while it is followed", a, board.hint?.from)
            touch(c)
            assertEquals(c, board.selected)
            assertNull(board.hint)
            assertEquals(0, activity.game?.score)

            touch(c)
            assertNull("a second touch lets go of the tile", board.selected)
        }
    }

    @Test
    fun theClockEndsTheGame() {
        open("1 3 500 2 700 0 PLAYING aabb" + ".".repeat(140))
        press(R.id.menu_primary)
        waitUntil("result") { shown(R.id.menu) }
        assertEquals(Phase.TIME_UP, onScreen { activity.game?.phase })
        assertEquals("500 points and two reshuffles", 600, GameStore(context).record)
    }

    private fun open(save: String?) {
        if (save != null) GameStore(context).game = Game.restore(save)
        val intent = Intent(context, GameActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        activity = instrumentation.startActivitySync(intent) as GameActivity
        waitUntil("layout") { activity.findViewById<View>(R.id.board).width > 0 }
    }

    private fun touch(cell: Int) {
        assertTrue(cell in 0 until Board.SIZE)
        val board = activity.findViewById<BoardView>(R.id.board)
        val point = board.touchPoint(cell)
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, now, action, point.x, point.y, 0)
            board.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    private fun press(id: Int) = onScreen {
        val view = activity.findViewById<View>(id)
        assertTrue("${(view as? Button)?.text} is not visible", view.isShown)
        assertTrue(view.performClick())
    }

    private fun shown(id: Int) = activity.findViewById<View>(id).isShown

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 5_000
        while (!onScreen(condition)) {
            check(SystemClock.uptimeMillis() < deadline) { "timed out: $what" }
            SystemClock.sleep(20)
        }
    }

    private fun <T> onScreen(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return checkNotNull(result).getOrThrow()
    }
}
