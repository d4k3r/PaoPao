package io.github.d4k3r.paopao.game

import kotlin.random.Random

/**
 * 16 × 9 tiles inside an 18 × 11 grid. The lane around the tiles always stays empty: the
 * connecting line may run through it. A cell holds 0 or a tile kind from 1 to [KINDS].
 */
class Board(private val cells: IntArray = IntArray(SIZE)) {

    operator fun get(cell: Int): Int = cells[cell]

    operator fun set(cell: Int, kind: Int) {
        cells[cell] = kind
    }

    fun isFree(x: Int, y: Int): Boolean = cells[cell(x, y)] == 0

    val isCleared: Boolean get() = cells.all { it == 0 }

    fun copyCells(): IntArray = cells.copyOf()

    /** Puts down a full set of tiles in random order. */
    fun deal(random: Random) {
        val tiles = IntArray(COLUMNS * ROWS) { it / COPIES + 1 }
        tiles.shuffle(random)
        var next = 0
        for (y in 1..ROWS) for (x in 1..COLUMNS) cells[cell(x, y)] = tiles[next++]
    }

    /** Swaps the remaining tiles among the cells they occupy. */
    fun shuffle(random: Random) {
        val occupied = cells.indices.filter { cells[it] != 0 }
        val kinds = occupied.map { cells[it] }.shuffled(random)
        occupied.forEachIndexed { i, cell -> cells[cell] = kinds[i] }
    }

    /** 144 characters, row by row: "." is empty, 0-9a-z are the kinds. */
    fun encode(): String = buildString(COLUMNS * ROWS) {
        for (y in 1..ROWS) for (x in 1..COLUMNS) {
            val kind = cells[cell(x, y)]
            append(if (kind == 0) '.' else SYMBOLS[kind - 1])
        }
    }

    companion object {
        const val COLUMNS = 16
        const val ROWS = 9
        const val WIDTH = COLUMNS + 2
        const val HEIGHT = ROWS + 2
        const val SIZE = WIDTH * HEIGHT
        const val KINDS = 36
        const val COPIES = COLUMNS * ROWS / KINDS

        private const val SYMBOLS = "0123456789abcdefghijklmnopqrstuvwxyz"

        fun cell(x: Int, y: Int): Int = x + y * WIDTH
        fun x(cell: Int): Int = cell % WIDTH
        fun y(cell: Int): Int = cell / WIDTH

        /** Reverses [encode]; null when the text is not a board. */
        fun decode(text: String): Board? {
            if (text.length != COLUMNS * ROWS) return null
            val board = Board()
            text.forEachIndexed { i, symbol ->
                val kind = if (symbol == '.') 0 else SYMBOLS.indexOf(symbol) + 1
                if (kind == 0 && symbol != '.') return null
                board[cell(i % COLUMNS + 1, i / COLUMNS + 1)] = kind
            }
            return board
        }
    }
}
