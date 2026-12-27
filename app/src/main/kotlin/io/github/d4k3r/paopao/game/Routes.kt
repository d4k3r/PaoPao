package io.github.d4k3r.paopao.game

import io.github.d4k3r.paopao.game.Board.Companion.HEIGHT
import io.github.d4k3r.paopao.game.Board.Companion.WIDTH
import io.github.d4k3r.paopao.game.Board.Companion.cell
import io.github.d4k3r.paopao.game.Board.Companion.x
import io.github.d4k3r.paopao.game.Board.Companion.y
import kotlin.math.max
import kotlin.math.min

/** Two tiles that can be removed and the corner points of the line between them. */
class Move(val from: Int, val to: Int, val route: IntArray) {
    operator fun contains(cell: Int) = cell == from || cell == to
}

/**
 * The line between two tiles: at most two turns, never across another tile. Returns its corner
 * points as cells, or null. Candidates are tried in the order the original game tries them, so
 * the same line is drawn.
 */
fun Board.findRoute(from: Int, to: Int): IntArray? {
    // The original always starts from the left tile, or from the upper one in a single column.
    val fromFirst = x(from) < x(to) || (x(from) == x(to) && from < to)
    val a = if (fromFirst) from else to
    val b = if (fromFirst) to else from
    val ax = x(a)
    val ay = y(a)
    val bx = x(b)
    val by = y(b)
    val upper = min(ay, by)
    val lower = max(ay, by)

    // A lane is usable only if both tiles can reach it in a straight line.
    val columns = max(reach(a, -1, 0), reach(b, -1, 0))..min(reach(a, 1, 0), reach(b, 1, 0))
    val rows = max(reach(a, 0, -1), reach(b, 0, -1))..min(reach(a, 0, 1), reach(b, 0, 1))

    fun viaColumn(x: Int) = x in columns && (upper + 1 until lower).all { isFree(x, it) }
    fun viaRow(y: Int) = y in rows && (ax + 1 until bx).all { isFree(it, y) }
    fun columnRoute(x: Int) = intArrayOf(a, cell(x, ay), cell(x, by), b)
    fun rowRoute(y: Int) = intArrayOf(a, cell(ax, y), cell(bx, y), b)

    if (ax == bx) {
        if ((upper + 1 until lower).all { isFree(ax, it) }) return intArrayOf(a, b)
        val lane = (ax - 1 downTo 0).firstOrNull(::viaColumn)
            ?: (ax + 1 until WIDTH).firstOrNull(::viaColumn)
        return lane?.let(::columnRoute)
    }
    if (ay == by) {
        if ((ax + 1 until bx).all { isFree(it, ay) }) return intArrayOf(a, b)
        val lane = (ay - 1 downTo 0).firstOrNull(::viaRow)
            ?: (ay + 1 until HEIGHT).firstOrNull(::viaRow)
        return lane?.let(::rowRoute)
    }

    if (viaColumn(bx)) return intArrayOf(a, cell(bx, ay), b)
    if (viaColumn(ax)) return intArrayOf(a, cell(ax, by), b)
    (ax + 1 until bx).firstOrNull(::viaColumn)?.let { return columnRoute(it) }
    val row = (upper + 1 until lower).firstOrNull(::viaRow)
        ?: (upper - 1 downTo 0).firstOrNull(::viaRow)
        ?: (lower + 1 until HEIGHT).firstOrNull(::viaRow)
    if (row != null) return rowRoute(row)
    val column = (ax - 1 downTo 0).firstOrNull(::viaColumn)
        ?: (bx + 1 until WIDTH).firstOrNull(::viaColumn)
    return column?.let(::columnRoute)
}

/** Any pair that can be removed now. Pairs with the [preferred] cell are looked at first. */
fun Board.findMove(preferred: Int? = null): Move? {
    if (preferred != null) {
        for (cell in 0 until Board.SIZE) findMove(preferred, cell)?.let { return it }
    }
    for (first in 0 until Board.SIZE) {
        for (second in first + 1 until Board.SIZE) findMove(first, second)?.let { return it }
    }
    return null
}

/** The move that removes exactly these two tiles, or null if the rules do not allow it. */
fun Board.findMove(from: Int, to: Int): Move? {
    if (from == to || this[from] == 0 || this[from] != this[to]) return null
    return findRoute(from, to)?.let { Move(from, to, it) }
}

/** The last free column (or row) when walking from a tile in one direction. */
private fun Board.reach(cell: Int, dx: Int, dy: Int): Int {
    var x = x(cell)
    var y = y(cell)
    while (x + dx in 0 until WIDTH && y + dy in 0 until HEIGHT && isFree(x + dx, y + dy)) {
        x += dx
        y += dy
    }
    return if (dx != 0) x else y
}
