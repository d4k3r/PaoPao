#!/usr/bin/env python3
"""Extract tiles, backgrounds, sounds and the icon from the original PAOPAO.EXE.

    python3 tools/extract_assets.py path/to/PAOPAO.EXE

Writes Android resources to app/original/res, which git ignores: the artwork belongs to
its authors, so every checkout generates its own copy from its own game.
"""

import argparse
import io
import sys
from pathlib import Path

import numpy as np
from PIL import Image

import original
from pixel_art import flatten_colours, mmpx_2x, to_rgba

OUTPUT = Path(__file__).resolve().parent.parent / "app" / "original" / "res"

# Sprite sheet: 9 columns of 40x50 cells, colours first, the matching masks 250 px below.
SHEET_SIZE, SHEET_COLUMNS, CELL = (360, 612), 9, (40, 50)
MASK_OFFSET, SPRITE_LEFT, SPRITE_TOP, SPRITE = 250, 4, 9, 32
# The sheet follows a mahjong set: 34 ordinary tiles, then two groups of four identical ones.
SHEET_SLOTS = [*range(34), 34, 38]
ATLAS_COLUMNS, ATLAS_CELL = 6, 128

BACKGROUND_SIZE = (600, 450)
SOUNDS = {201: "deselect", 202: "select", 203: "match", 204: "wrong", 205: "level_up", 206: "stuck"}
ICON_SIZE = 432


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("exe", type=Path, help="PAOPAO.EXE from the original game")
    exe = parser.parse_args().exe
    if not original.is_known_build(exe):
        print("warning: this is not the build the tool was written for", file=sys.stderr)

    image = original.unpack(str(exe))
    images = []
    for data in original.pictures(image):
        try:
            images.append((Image.open(io.BytesIO(data)), data))
        except OSError:
            continue                                    # the marker matched random bytes

    drawable, raw = OUTPUT / "drawable-nodpi", OUTPUT / "raw"
    drawable.mkdir(parents=True, exist_ok=True)
    raw.mkdir(parents=True, exist_ok=True)

    sheet = next(i for i, _ in images if i.size == SHEET_SIZE)
    sprite_atlas(sheet).save(drawable / "sprites.webp", lossless=True)

    backgrounds = [data for i, data in images if i.size == BACKGROUND_SIZE]
    for number, data in enumerate(backgrounds, start=1):
        (drawable / f"level_{number}.jpg").write_bytes(data)

    icon = next(i for i, _ in images if i.format == "ICO")
    launcher_icon(icon).save(drawable / "ic_launcher_dragon.webp", lossless=True)

    sounds = original.custom_resources(str(exe), image)
    for number, name in SOUNDS.items():
        (raw / f"{name}.wav").write_bytes(sounds[number])

    print(f"{len(SHEET_SLOTS)} tiles, {len(backgrounds)} backgrounds, {len(SOUNDS)} sounds -> {OUTPUT}")


def sprite_atlas(sheet):
    pixels = np.asarray(sheet.convert("RGB"))
    rows = (len(SHEET_SLOTS) + ATLAS_COLUMNS - 1) // ATLAS_COLUMNS
    atlas = Image.new("RGBA", (ATLAS_COLUMNS * ATLAS_CELL, rows * ATLAS_CELL))
    for kind, slot in enumerate(SHEET_SLOTS):
        left = slot % SHEET_COLUMNS * CELL[0] + SPRITE_LEFT
        top = slot // SHEET_COLUMNS * CELL[1] + SPRITE_TOP
        colour = pixels[top:top + SPRITE, left:left + SPRITE]
        mask = pixels[top + MASK_OFFSET:top + MASK_OFFSET + SPRITE, left:left + SPRITE]
        sprite = mmpx_2x(flatten_colours(colour, mask.sum(axis=2) < 384))
        # Whole-number enlargement here, so the phone only ever has to scale down.
        tile = Image.fromarray(to_rgba(sprite)).resize((ATLAS_CELL, ATLAS_CELL), Image.NEAREST)
        atlas.paste(tile, (kind % ATLAS_COLUMNS * ATLAS_CELL, kind // ATLAS_COLUMNS * ATLAS_CELL))
    return atlas


def launcher_icon(icon):
    """The game's own icon inside the safe zone of an adaptive-icon foreground."""
    scale = 7
    dragon = icon.convert("RGBA").resize((32 * scale, 32 * scale), Image.NEAREST)
    canvas = Image.new("RGBA", (ICON_SIZE, ICON_SIZE))
    canvas.paste(dragon, ((ICON_SIZE - 32 * scale) // 2,) * 2)
    return canvas


if __name__ == "__main__":
    main()
