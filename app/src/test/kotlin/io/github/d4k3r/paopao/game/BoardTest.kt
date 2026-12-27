package io.github.d4k3r.paopao.game

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BoardTest {

    @Test
    fun `a deal has four tiles of every kind and an empty lane around them`() {
        val board = Board().apply { deal(Random(1)) }
        val kinds = (0 until Board.SIZE).map { board[it] }.filter { it != 0 }.groupingBy { it }.eachCount()
        assertEquals((1..Board.KINDS).associateWith { 4 }, kinds)
        for (cell in 0 until Board.SIZE) {
            val inside = Board.x(cell) in 1..Board.COLUMNS && Board.y(cell) in 1..Board.ROWS
            assertEquals(inside, board[cell] != 0)
        }
    }

    @Test
    fun `a shuffle keeps the tiles and the shape of the board`() {
        val before = "ab..cd".padEnd(144, '.').replaceRange(100, 104, "abcd")
        val board = checkNotNull(Board.decode(before)).apply { shuffle(Random(3)) }
        val after = board.encode()
        assertNotEquals(before, after)
        assertEquals(before.toList().sorted(), after.toList().sorted())
        assertEquals(before.map { it == '.' }, after.map { it == '.' })
    }

    @Test
    fun `a board survives encoding`() {
        val text = Board().apply { deal(Random(5)) }.encode()
        assertEquals(text, checkNotNull(Board.decode(text)).encode())
    }

    @Test
    fun `damaged text is not a board`() {
        assertNull(Board.decode(""))
        assertNull(Board.decode("a".repeat(143)))
        assertNull(Board.decode("?".repeat(144)))
    }

    @Test
    fun `a shift reports where every tile came from`() {
        for (shift in Shift.entries) {
            val before = Board().apply { deal(Random(shift.ordinal)) }
            val gaps = Random(9)
            repeat(60) { before[Board.cell(gaps.nextInt(1, 17), gaps.nextInt(1, 10))] = 0 }
            val after = checkNotNull(Board.decode(before.encode()))
            val origins = shift.apply(after) ?: IntArray(Board.SIZE) { it }
            val occupied = (0 until Board.SIZE).filter { after[it] != 0 }
            for (cell in occupied) assertEquals("$shift", before[origins[cell]], after[cell])
            assertEquals("$shift", occupied.size, occupied.map { origins[it] }.toSet().size)
        }
    }

    @Test
    fun `a hint prefers the selected tile`() {
        val board = checkNotNull(Board.decode("aa".padEnd(142, '.') + "bb"))
        val last = Board.cell(16, 9)
        assertEquals(Board.cell(1, 1), board.findMove()?.from)
        assertEquals(last, board.findMove(preferred = last)?.from)
        // A selected tile without a partner must not hide the other moves.
        board[Board.cell(8, 5)] = 3
        assertEquals(Board.cell(1, 1), board.findMove(preferred = Board.cell(8, 5))?.from)
    }

    @Test
    fun `equal tiles touching each other are connected by a straight line`() {
        val board = checkNotNull(Board.decode("aa".padEnd(144, '.')))
        val route = board.findRoute(Board.cell(1, 1), Board.cell(2, 1))
        assertArrayEquals(intArrayOf(Board.cell(1, 1), Board.cell(2, 1)), route)
        assertTrue(board.findMove(Board.cell(1, 1), Board.cell(1, 1)) == null)
    }
}
