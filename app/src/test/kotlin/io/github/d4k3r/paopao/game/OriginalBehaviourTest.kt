package io.github.d4k3r.paopao.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Compares the rules with answers recorded from the machine code of the 2002 game, see
 * tools/make_fixtures.py.
 */
class OriginalBehaviourTest {

    @Test
    fun `tiles shift the way they do in the original`() {
        val cases = lines("original_shifts.txt")
        assertEquals(150, cases.size)
        for (case in cases) {
            val (level, before, after) = case.split(" ")
            val board = board(before)
            Shift.entries[level.toInt()].apply(board)
            assertEquals("level $level, $before", after, board.encode())
        }
    }

    @Test
    fun `lines take the same route as in the original`() {
        var connected = 0
        for (case in lines("original_routes.txt")) {
            val fields = case.split(" ")
            val board = board(fields[0])
            for (query in fields.drop(1)) {
                val (tiles, expected) = query.split("=")
                val (from, to) = cells(tiles)
                val route = board.findRoute(from, to)
                assertEquals("$tiles on ${fields[0]}", expected, describe(route))
                assertEquals("the direction must not matter", expected, describe(board.findRoute(to, from)))
                if (route != null) connected++
            }
        }
        assertTrue("only $connected connected pairs", connected > 500)
    }

    @Test
    fun `dead ends are recognised like in the original`() {
        val cases = lines("original_moves.txt").map { it.split(" ") }
        assertEquals(60, cases.count { it[0] == "stuck" })
        for ((answer, text) in cases) {
            val move = board(text).findMove()
            assertEquals(text, answer, if (move == null) "stuck" else "move")
        }
    }

    private fun lines(name: String) =
        checkNotNull(javaClass.getResource("/$name")).readText().trim().lines()

    private fun board(text: String) = checkNotNull(Board.decode(text))

    private fun cells(points: String) = points.split("-").map { point ->
        val (x, y) = point.split(",").map(String::toInt)
        Board.cell(x, y)
    }

    private fun describe(route: IntArray?) =
        route?.joinToString("-") { "${Board.x(it)},${Board.y(it)}" } ?: "none"
}
