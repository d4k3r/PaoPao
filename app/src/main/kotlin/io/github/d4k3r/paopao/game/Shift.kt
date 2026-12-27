package io.github.d4k3r.paopao.game

import io.github.d4k3r.paopao.game.Board.Companion.COLUMNS
import io.github.d4k3r.paopao.game.Board.Companion.ROWS
import io.github.d4k3r.paopao.game.Board.Companion.WIDTH
import io.github.d4k3r.paopao.game.Board.Companion.cell

/**
 * Where the remaining tiles go after a pair is removed, in level order. Each line of cells
 * starts at the edge its tiles are pulled towards.
 */
enum class Shift(private val lines: List<IntProgression>) {
    NONE(emptyList()),
    UP(columns(1..ROWS)),
    DOWN(columns(ROWS downTo 1)),
    LEFT(rows(1..COLUMNS)),
    RIGHT(rows(COLUMNS downTo 1)),

    /** The left half goes to the left edge, the right half to the right edge. */
    APART(rows(1..COLUMNS / 2) + rows(COLUMNS downTo COLUMNS / 2 + 1)),

    /** Both halves go to the middle. */
    TOGETHER(rows(COLUMNS / 2 downTo 1) + rows(COLUMNS / 2 + 1..COLUMNS));

    /**
     * Closes the gaps. Returns the cell each tile came from, indexed by the cell it is in now,
     * or null when nothing had to move.
     */
    fun apply(board: Board): IntArray? {
        var origins: IntArray? = null
        for (line in lines) {
            var target = line.first
            for (cell in line) {
                if (board[cell] == 0) continue
                if (cell != target) {
                    board[target] = board[cell]
                    board[cell] = 0
                    origins = origins ?: IntArray(Board.SIZE) { it }
                    origins[target] = cell
                }
                target += line.step
            }
        }
        return origins
    }
}

private fun columns(ys: IntProgression) = (1..COLUMNS).map { x ->
    IntProgression.fromClosedRange(cell(x, ys.first), cell(x, ys.last), ys.step * WIDTH)
}

private fun rows(xs: IntProgression) = (1..ROWS).map { y ->
    IntProgression.fromClosedRange(cell(xs.first, y), cell(xs.last, y), xs.step)
}
