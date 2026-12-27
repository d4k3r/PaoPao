package io.github.d4k3r.paopao.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import io.github.d4k3r.paopao.game.Board
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * All 36 tiles, plain and selected, drawn once at the exact size they have on the screen. A frame
 * of the game then only copies rectangles out of a single bitmap.
 */
class TileSet(sprites: Bitmap, val width: Int, val height: Int, private val colours: TileColours) {

    /** Thickness of the block, visible to the right of a tile and below it. */
    val depth = depthFor(height)

    private val slotWidth = width + depth
    private val slotHeight = height + depth
    private val bitmap: Bitmap
    private val source = Rect()
    private val target = RectF()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    init {
        val drawn = Bitmap.createBitmap(
            slotWidth * COLUMNS * 2, slotHeight * ROWS, Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(drawn)
        for (kind in 1..Board.KINDS) for (selected in listOf(false, true)) {
            locate(kind, selected)
            val x = source.left.toFloat()
            val y = source.top.toFloat()
            drawBlock(canvas, x, y, selected)
            drawSprite(canvas, sprites, kind, x, y)
        }
        // Lives in GPU memory from here on, so nothing has to be uploaded while playing.
        bitmap = drawn.copy(Bitmap.Config.HARDWARE, false)
        drawn.recycle()
    }

    fun draw(canvas: Canvas, kind: Int, selected: Boolean, x: Float, y: Float) {
        locate(kind, selected)
        target.set(x, y, x + slotWidth, y + slotHeight)
        canvas.drawBitmap(bitmap, source, target, paint)
    }

    fun recycle() = bitmap.recycle()

    private fun locate(kind: Int, selected: Boolean) {
        val column = (kind - 1) % COLUMNS + if (selected) COLUMNS else 0
        val row = (kind - 1) / COLUMNS
        source.set(0, 0, slotWidth, slotHeight)
        source.offsetTo(column * slotWidth, row * slotHeight)
    }

    private fun drawBlock(canvas: Canvas, x: Float, y: Float, selected: Boolean) {
        val right = x + width
        val bottom = y + height
        val unit = height / 50f                     // the original tile is 50 pixels high
        val edge = 3 * unit

        fill(canvas, blend(colours.side, colours.light, 0.25f),
            right, y, right + depth, y + depth, right + depth, bottom + depth, right, bottom)
        fill(canvas, blend(colours.side, colours.outline, 0.25f),
            x, bottom, right, bottom, right + depth, bottom + depth, x + depth, bottom + depth)
        fill(canvas, colours.outline, x, y, right, y, right, bottom, x, bottom)
        fill(canvas, colours.shade,
            x + unit, y + unit, right, y + unit, right, bottom - unit, x + unit, bottom - unit)
        fill(canvas, colours.light,
            x + unit, y + unit, right, y + unit, right, bottom - unit,
            right - edge, bottom - edge, right - edge, y + edge, x + edge, y + edge)

        val (from, to) = if (selected) colours.selectedFace else colours.face
        val face = Paint().apply {
            shader = LinearGradient(x, bottom, right, y, from, to, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(x + edge, y + edge, right - edge, bottom - edge, face)
    }

    private fun drawSprite(canvas: Canvas, sprites: Bitmap, kind: Int, x: Float, y: Float) {
        val cell = sprites.width / COLUMNS
        val from = Rect(0, 0, cell, cell)
        from.offsetTo((kind - 1) % COLUMNS * cell, (kind - 1) / COLUMNS * cell)
        val size = (min(width, height) * SPRITE_SIZE).roundToInt()
        val left = (x + (width - size) / 2f).roundToInt()
        val top = (y + (height - size) / 2f).roundToInt()
        canvas.drawBitmap(sprites, from, Rect(left, top, left + size, top + size), paint)
    }

    private fun fill(canvas: Canvas, colour: Int, vararg points: Float) {
        val path = Path().apply {
            moveTo(points[0], points[1])
            for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
            close()
        }
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour })
    }

    companion object {
        /** Layout of the sprite atlas written by tools/extract_assets.py. */
        private const val COLUMNS = 6
        private const val ROWS = Board.KINDS / COLUMNS

        private const val SPRITE_SIZE = 0.82f

        fun depthFor(height: Int) = (height * 0.1f).roundToInt()

        private fun blend(from: Int, to: Int, share: Float): Int {
            fun channel(shift: Int): Int {
                val a = from shr shift and 0xFF
                val b = to shr shift and 0xFF
                return (a + (b - a) * share).roundToInt() shl shift
            }
            return (0xFF shl 24) or channel(16) or channel(8) or channel(0)
        }
    }
}
