# The original game

These are the rules of the 2002 Windows game, read from its machine code rather than from
memory or from later remakes. Function addresses refer to the unpacked image that
[`tools/original.py`](../tools/original.py) produces.

| | |
|---|---|
| Title | Kawai 連連看 2 ("Kawai Lianliankan 2"), project name `D4S` |
| Author | CHEN PROGRAM STUDY, compiled 18 January 2002 |
| Built with | Visual Basic 5, native x86 code, packed with ASPack |

`Data/iexplore.exe` next to the game is an ordinary Internet Explorer binary added by a later
repack. The game does not use it.

## Board

- 16 × 9 tiles, 144 in total: 36 kinds, four of each.
- The board array is 18 × 11, so there is one empty lane around the tiles. The connecting line
  may run through that lane.
- The deal (`4a8720`) puts the tiles down in order and then shuffles them (`4a90b0`) until at
  least one pair can be removed. Nothing else is checked: a deal is not guaranteed to be
  solvable, and tiles are not placed closer or further apart to tune the difficulty.

## Removing a pair

Two tiles of the same kind are removed when a line with at most two turns connects them without
crossing another tile (`4ae690`). Candidates are tried in a fixed order:

1. a straight line;
2. one turn: first the corner in the row of the left tile, then the one in its column;
3. two turns between the tiles;
4. two turns outside: nearest lane first, above, below, left, right.

The line stays on screen for 250 ms. After every pair the game looks for another possible move
(`4ae4d0`).

## Levels

There are seven levels. The only thing that changes, apart from the tile colour and the picture
behind the board, is where tiles go after a pair is removed:

| Level | Movement | Code | Dead ends |
|---|---|---|---|
| 1 | none | | 1.1 |
| 2 | up | `4a94b0` | 2.1 |
| 3 | down | `4a9710` | 2.0 |
| 4 | left | `4a9980` | 5.1 |
| 5 | right | `4a9be0` | 5.0 |
| 6 | apart: left half to the left edge, right half to the right edge | `4a9e50` | 1.4 |
| 7 | together: both halves to the middle | `4aa4f0` | 4.2 |

There is no separate difficulty setting, and difficulty does not simply grow with the level. The
last column is the average number of times a board ran out of moves in 400 simulated games that
picked random legal pairs. Levels 4, 5 and 7 pack the tiles into solid rows, which leaves fewer
free lanes and uses up reshuffles several times faster than levels 1 and 6.

## Time, reshuffles and score

- Every level lasts 600 seconds, shown as a shrinking bar.
- When no move is left the remaining tiles are reshuffled in place, which costs one reshuffle.
  The game starts with 10 of them and each finished level adds one. Running out with no moves
  left ends the game.
- 20 points for each pair.
- Finishing a level: 1 point for each second left.
- Finishing level 7: the seconds left plus 50 points for each remaining reshuffle, including the
  one this level just added.
- Running out of time ends the game and still pays 50 points for each remaining reshuffle.

The original has no hints and no pause.

## Artwork and sound

- Tiles are 32 × 32 sprites in a 360 × 612 sheet with separate masks. The bundled `PaoPao.bmp`
  is a resized screenshot, so the sheet is the better source.
- Seven 600 × 450 backgrounds, one for each level.
- Six tile colours. A new one is picked at random for every level, never the same twice in a row.
- Sounds: 201 deselect, 202 select, 203 match, 204 wrong pair and time out, 205 level finished,
  206 reshuffle.
