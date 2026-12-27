#!/usr/bin/env python3
"""Record how the original game behaves, as reference data for the unit tests.

    python3 tools/make_fixtures.py path/to/PAOPAO.EXE

The files hold only made-up boards and the answers the original code gave for them.
A board is 144 characters, row by row: "." is empty, 0-9a-z are the 36 kinds.
"""

import argparse
import random
from pathlib import Path

import original

OUTPUT = Path(__file__).resolve().parent.parent / "app" / "src" / "test" / "resources"
KINDS = "0123456789abcdefghijklmnopqrstuvwxyz"


def encode(board):
    return "".join("." if k == 0 else KINDS[k - 1] for row in board[1:10] for k in row[1:17])


def shifts(game, rng):
    for level in range(1, 7):
        for _ in range(25):
            board = original.random_board(rng, rng.random(), 36)
            yield f"{level} {encode(board)} {encode(game.shift(level, board))}"


def routes(game, rng):
    for _ in range(60):
        board = original.random_board(rng, rng.uniform(0.1, 0.9), 36)
        tiles = [(x, y) for y in range(1, 10) for x in range(1, 17) if board[y][x]]
        answers = []
        for _ in range(24):
            (x1, y1), (x2, y2) = rng.sample(tiles, 2)
            route = game.route(board, x1, y1, x2, y2)
            line = "-".join(f"{x},{y}" for x, y in route) if route else "none"
            answers.append(f"{x1},{y1}-{x2},{y2}={line}")
        yield f"{encode(board)} {' '.join(answers)}"


def moves(game, rng, per_answer=60):
    wanted = {True: per_answer, False: per_answer}
    while any(wanted.values()):
        board = original.random_board(rng, rng.uniform(0.02, 1.0), 36)
        answer = game.has_move(board)
        if wanted[answer]:
            wanted[answer] -= 1
            yield f"{'move' if answer else 'stuck'} {encode(board)}"


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("exe", type=Path, help="PAOPAO.EXE from the original game")
    exe = parser.parse_args().exe
    if not original.is_known_build(exe):
        parser.error("function addresses are only known for the 2002 build of PAOPAO.EXE")

    game = original.Routines(original.unpack(str(exe)))
    rng = random.Random(2002)
    OUTPUT.mkdir(parents=True, exist_ok=True)
    for name, cases in (("shifts", shifts), ("routes", routes), ("moves", moves)):
        lines = list(cases(game, rng))
        (OUTPUT / f"original_{name}.txt").write_text("\n".join(lines) + "\n")
        print(f"original_{name}.txt: {len(lines)} lines")


if __name__ == "__main__":
    main()
