package io.github.d4k3r.paopao.ui

/**
 * Colours of the block a sprite sits on. A face runs from its lower left corner to its upper
 * right one.
 */
class TileColours(
    val face: Pair<Int, Int>,
    val selectedFace: Pair<Int, Int>,
    val light: Int,
    val shade: Int,
    val side: Int,
    val outline: Int,
) {
    companion object {
        /** The six colours of the original, measured on its sprite sheet. */
        val ORIGINAL = listOf(
            TileColours( // green
                face = rgb(0xE1FCC7) to rgb(0xE1FCC7), selectedFace = rgb(0x50FC50) to rgb(0x50FC50),
                light = rgb(0xFCFFF4), shade = rgb(0xAFC0A0), side = rgb(0x26A315), outline = rgb(0x346434),
            ),
            TileColours( // pink
                face = rgb(0xFEDBFC) to rgb(0xFEDBFC), selectedFace = rgb(0xFC85F9) to rgb(0xFC85F9),
                light = rgb(0xFFFCFF), shade = rgb(0xD0A6C6), side = rgb(0xD220B4), outline = rgb(0x8D3367),
            ),
            TileColours( // cyan
                face = rgb(0xD3FDFC) to rgb(0xD3FDFC), selectedFace = rgb(0x58DDFE) to rgb(0x58DDFE),
                light = rgb(0xF8FFFF), shade = rgb(0xA3BFC8), side = rgb(0x0431C8), outline = rgb(0x150C41),
            ),
            TileColours( // yellow
                face = rgb(0xF9FED6) to rgb(0xF9FED6), selectedFace = rgb(0xFCCD7D) to rgb(0xFCCD7D),
                light = rgb(0xFFFFF6), shade = rgb(0xC6BBA3), side = rgb(0xF1B436), outline = rgb(0x553832),
            ),
            TileColours( // violet
                face = rgb(0xE6CFEB) to rgb(0xDEDADF), selectedFace = rgb(0xC46FF2) to rgb(0xD6B4EA),
                light = rgb(0xFFFFFF), shade = rgb(0xB09BAA), side = rgb(0x8821A7), outline = rgb(0x543834),
            ),
            TileColours( // orange
                face = rgb(0xF6C49A) to rgb(0xF3EAD8), selectedFace = rgb(0xFF6A18) to rgb(0xFFD8C6),
                light = rgb(0xFFFEF6), shade = rgb(0xC29B88), side = rgb(0xDB5120), outline = rgb(0x523934),
            ),
        )

        /** Lights far fewer OLED pixels than any of the original colours. */
        val DARK = TileColours(
            face = rgb(0x2A2E35) to rgb(0x33383F), selectedFace = rgb(0x5C6B80) to rgb(0x7587A0),
            light = rgb(0x474D57), shade = rgb(0x1D2025), side = rgb(0x15171B), outline = rgb(0x0A0B0D),
        )

        private fun rgb(value: Int) = value or (0xFF shl 24)
    }
}
