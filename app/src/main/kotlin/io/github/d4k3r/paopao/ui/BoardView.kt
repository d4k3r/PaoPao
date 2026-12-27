package io.github.d4k3r.paopao.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import io.github.d4k3r.paopao.R
import io.github.d4k3r.paopao.game.Board
import io.github.d4k3r.paopao.game.Game
import io.github.d4k3r.paopao.game.Move
import kotlin.math.min

/**
 * Draws the board and reports taps. It redraws only when something changes: a tap, a hint, or the
 * few frames of a slide. Between moves it costs nothing.
 */
class BoardView(context: Context, attributes: AttributeSet?) : View(context, attributes) {

    var onTileTapped: (cell: Int) -> Unit = {}

    var selected: Int? = null
        set(value) {
            field = value
            invalidate()
        }

    var hint: Move? = null
        set(value) {
            field = value
            invalidate()
        }

    private var board = Board()
    private var colours = TileColours.ORIGINAL[0]
    private var picture: Bitmap? = null
    private var tiles: TileSet? = null
    private var sliding: Sliding? = null

    private var tileWidth = 0
    private var tileHeight = 0
    private var left = 0f
    private var top = 0f
    private var lane = 0f                           // room around the tiles for the line

    private val pictureBounds = RectF()
    private val picturePaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 115 }
    private val routePath = Path()
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val easing = DecelerateInterpolator()

    /** A removed pair: the line is shown over the old board, then the tiles slide. */
    private class Sliding(
        val before: IntArray,
        val from: Int,
        val to: Int,
        val removal: Game.Removal,
        val startedAt: Long,
    ) {
        val origins = removal.origins
        val slidesVertically = origins != null &&
            origins.indices.any { Board.y(origins[it]) != Board.y(it) }

        /** The cell where a tile is drawn while the line is shown. */
        fun originOf(cell: Int) = origins?.get(cell) ?: cell
    }

    fun show(board: Board, colours: TileColours, picture: Bitmap?) {
        this.board = board
        this.colours = colours
        this.picture = picture
        sliding = null
        selected = null
        hint = null
        rebuildTiles()
    }

    /**
     * Animates a pair that has just been removed from the board. [before] is the board as it was.
     * Returns how long the animation takes.
     */
    fun animateRemoval(before: IntArray, from: Int, to: Int, removal: Game.Removal): Long {
        selected = null
        hint = null
        sliding = Sliding(before, from, to, removal, SystemClock.uptimeMillis())
        invalidate()
        return if (removal.origins == null) ROUTE_MS else ROUTE_MS + SLIDE_MS
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = rebuildTiles()

    private fun rebuildTiles() {
        if (width == 0 || height == 0) return
        // Tiles as large as the view allows, between square and the 4:5 of the original.
        val byWidth = width / (Board.COLUMNS + 2 * LANE + 0.1f)
        val byHeight = height / (Board.ROWS + 2 * LANE + 0.1f)
        tileHeight = min(byHeight, byWidth * 1.25f).toInt()
        tileWidth = min(byWidth, tileHeight.toFloat()).toInt()
        val depth = TileSet.depthFor(tileHeight)
        lane = tileHeight * LANE
        left = ((width - tileWidth * Board.COLUMNS - depth) / 2).toFloat()
        top = ((height - tileHeight * Board.ROWS - depth) / 2).toFloat()

        picture?.let {
            val boardHeight = tileHeight * Board.ROWS.toFloat()
            val half = boardHeight * it.width / it.height / 2
            val middle = left + tileWidth * Board.COLUMNS / 2f
            pictureBounds.set(middle - half, top, middle + half, top + boardHeight)
        }

        val unscaled = BitmapFactory.Options().apply { inScaled = false }
        val sprites = BitmapFactory.decodeResource(resources, R.drawable.sprites, unscaled)
        tiles?.recycle()
        tiles = TileSet(sprites, tileWidth, tileHeight, colours)
        sprites.recycle()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val tiles = tiles ?: return
        picture?.let { canvas.drawBitmap(it, null, pictureBounds, picturePaint) }

        val sliding = sliding
        val elapsed = if (sliding == null) 0 else drawingTime - sliding.startedAt
        when {
            sliding == null -> drawResting(canvas, tiles)
            elapsed < ROUTE_MS -> {
                drawRemoval(canvas, tiles, sliding)
                postInvalidateDelayed(ROUTE_MS - elapsed)
            }
            sliding.origins != null && elapsed < ROUTE_MS + SLIDE_MS -> {
                val share = easing.getInterpolation((elapsed - ROUTE_MS).toFloat() / SLIDE_MS)
                drawSliding(canvas, tiles, sliding, share)
                postInvalidateOnAnimation()
            }
            else -> {
                this.sliding = null
                drawResting(canvas, tiles)
            }
        }
    }

    private fun drawResting(canvas: Canvas, tiles: TileSet) {
        val hint = hint
        for (cell in 0 until Board.SIZE) {
            if (board[cell] == 0) continue
            val marked = cell == selected || cell == hint?.from || cell == hint?.to
            tiles.draw(canvas, board[cell], marked, tileLeft(cell), tileTop(cell))
        }
        hint?.let {
            drawRoute(canvas, it.route, HINT_OUTER, HINT_INNER)
            drawFrame(canvas, it.from, HINT_INNER)
            drawFrame(canvas, it.to, HINT_INNER)
        }
        selected?.let { drawFrame(canvas, it, SELECTED) }
    }

    private fun drawRemoval(canvas: Canvas, tiles: TileSet, sliding: Sliding) {
        val chosen = selected?.let(sliding::originOf)
        for (cell in 0 until Board.SIZE) {
            if (sliding.before[cell] == 0) continue
            val marked = cell == sliding.from || cell == sliding.to || cell == chosen
            tiles.draw(canvas, sliding.before[cell], marked, tileLeft(cell), tileTop(cell))
        }
        chosen?.let { drawFrame(canvas, it, SELECTED) }
        drawRoute(canvas, sliding.removal.route, ROUTE_OUTER, ROUTE_INNER)
    }

    private fun drawSliding(canvas: Canvas, tiles: TileSet, sliding: Sliding, share: Float) {
        // Neighbours overlap by the thickness of a tile, so draw along the direction of the slide.
        for (i in 0 until Board.SIZE) {
            val cell = if (sliding.slidesVertically) {
                Board.cell(i / Board.HEIGHT, i % Board.HEIGHT)
            } else {
                i
            }
            if (board[cell] == 0) continue
            val origin = sliding.originOf(cell)
            val x = tileLeft(origin) + (tileLeft(cell) - tileLeft(origin)) * share
            val y = tileTop(origin) + (tileTop(cell) - tileTop(origin)) * share
            tiles.draw(canvas, board[cell], cell == selected, x, y)
        }
    }

    private fun drawFrame(canvas: Canvas, cell: Int, colour: Int) {
        val stroke = tileHeight * 0.06f
        linePaint.color = colour
        linePaint.strokeWidth = stroke
        val x = tileLeft(cell) + stroke / 2
        val y = tileTop(cell) + stroke / 2
        canvas.drawRect(x, y, x + tileWidth - stroke, y + tileHeight - stroke, linePaint)
    }

    private fun drawRoute(canvas: Canvas, route: IntArray, outer: Int, inner: Int) {
        routePath.rewind()
        route.forEachIndexed { i, cell ->
            val x = middleX(Board.x(cell))
            val y = middleY(Board.y(cell))
            if (i == 0) routePath.moveTo(x, y) else routePath.lineTo(x, y)
        }
        linePaint.color = outer
        linePaint.strokeWidth = tileHeight * 0.17f
        canvas.drawPath(routePath, linePaint)
        linePaint.color = inner
        linePaint.strokeWidth = tileHeight * 0.07f
        canvas.drawPath(routePath, linePaint)
    }

    private fun tileLeft(cell: Int) = left + (Board.x(cell) - 1) * tileWidth
    private fun tileTop(cell: Int) = top + (Board.y(cell) - 1) * tileHeight

    /** The outer lanes are narrower than a tile, so the line stays close to the board. */
    private fun middleX(x: Int): Float = when (x) {
        0 -> left - lane / 2
        Board.WIDTH - 1 -> left + Board.COLUMNS * tileWidth + TileSet.depthFor(tileHeight) + lane / 2
        else -> left + (x - 0.5f) * tileWidth
    }

    private fun middleY(y: Int): Float = when (y) {
        0 -> top - lane / 2
        Board.HEIGHT - 1 -> top + Board.ROWS * tileHeight + TileSet.depthFor(tileHeight) + lane / 2
        else -> top + (y - 0.5f) * tileHeight
    }

    @SuppressLint("ClickableViewAccessibility")     // a tap means a tile, not the view
    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Fingers of both hands may overlap, so every finger that goes down counts.
        if (event.actionMasked == MotionEvent.ACTION_DOWN ||
            event.actionMasked == MotionEvent.ACTION_POINTER_DOWN
        ) {
            val finger = event.actionIndex
            tileAt(event.getX(finger), event.getY(finger))?.let(onTileTapped)
        }
        return true
    }

    /** The tile under a finger, also when the tiles are about to slide or already sliding. */
    private fun tileAt(x: Float, y: Float): Int? {
        if (tileWidth == 0) return null
        if (x < left - lane || y < top - lane) return null
        if (x > left + Board.COLUMNS * tileWidth + lane) return null
        if (y > top + Board.ROWS * tileHeight + lane) return null
        val column = ((x - left) / tileWidth).toInt().coerceIn(0, Board.COLUMNS - 1)
        val row = ((y - top) / tileHeight).toInt().coerceIn(0, Board.ROWS - 1)
        val shown = Board.cell(column + 1, row + 1)

        return (0 until Board.SIZE).firstOrNull { board[it] != 0 && shownAt(it) == shown }
    }

    /** The cell where the player sees a tile now: until a slide is half over, the old one. */
    private fun shownAt(cell: Int): Int {
        val sliding = sliding ?: return cell
        val elapsed = SystemClock.uptimeMillis() - sliding.startedAt
        return if (elapsed > ROUTE_MS + SLIDE_MS / 2) cell else sliding.originOf(cell)
    }

    /** Where to put a finger to hit the tile of this cell. */
    internal fun touchPoint(cell: Int): PointF {
        val shown = shownAt(cell)
        return PointF(middleX(Board.x(shown)), middleY(Board.y(shown)))
    }

    private companion object {
        const val ROUTE_MS = 250L                   // as long as in the original
        const val SLIDE_MS = 160L

        const val LANE = 0.3f                       // in tiles

        const val ROUTE_OUTER = 0xFFD8281C.toInt()
        const val ROUTE_INNER = 0xFFFFE45C.toInt()
        const val HINT_OUTER = 0xFF0B5E3A.toInt()
        const val HINT_INNER = 0xFF4DF09A.toInt()
        const val SELECTED = 0xFFFFC21F.toInt()
    }
}
