#!/usr/bin/env python3
"""Build the twenty designed gardens and verify their supplied solutions."""
import argparse
import json
import random
from collections import deque
from pathlib import Path

NORTH, EAST, SOUTH, WEST = 1, 2, 4, 8
DIRECTIONS = ((-1, 0, NORTH, SOUTH), (0, 1, EAST, WEST),
              (1, 0, SOUTH, NORTH), (0, -1, WEST, EAST))

# Routes are designed explicitly. Two digits denote row and column; separate
# routes share connections and introduce branches without changing the rules.
GARDENS = [
    (3, "First light", ["10 11 12"], ["12"], "Select the middle node to turn it clockwise. Let the light reach the flower."),
    (3, "A gentle turn", ["20 10 11 12"], ["12"], "An elbow changes the direction of light. Match both ends of a connection."),
    (3, "Morning dew", ["20 21 11 01 02"], ["02"], "Follow the path from the glowing source to the flower."),
    (3, "Take your time", ["20 21 22 12 11 01"], ["01"], "There is no timer. Undo reverses your last turn; reset starts this garden again."),
    (4, "Stone path", ["30 20 21 22 12 13 03"], ["03"], "Some nodes lead nowhere. Look for a connected route."),
    (4, "Quiet corner", ["30 31 21 11 12 22 23 13 03"], ["03"], "A connection carries light only when both neighboring ports meet."),
    (4, "Garden gate", ["30 20 10 11 12 02 03"], ["03"], "Nodes with a lock stay in place. Work around their connections."),
    (4, "Follow the glow", ["30 31 32 22 12 11 01 02 03"], ["03"], "A hint highlights a useful node. Turn it and watch the light change."),
    (4, "Two blossoms", ["30 20 21 11 12 13 03", "11 01 02"], ["03", "02"], "Branching nodes can feed more than one flower. Light every flower to finish."),
    (4, "Twin paths", ["30 31 21 11 10 00", "11 12 22 23 13 03"], ["00", "03"], "Both flowers share one source. Keep the branching connection intact."),
    (4, "Golden hour", ["30 20 10 11 12 02 03", "12 22 23 33"], ["03", "33"], "Follow each branch before deciding which node to turn."),
    (4, "Fern crossing", ["30 31 21 11 01 02 03", "21 22 23 13"], ["03", "13"], "The shortest-looking route may not be the route that reaches both flowers."),
    (5, "Pebble border", ["40 30 31 21 11 12 13 03 04"], ["04"], "Stone cells do not carry light. Find a route around them."),
    (5, "Hidden spring", ["40 41 31 21 22 12 02 03 04", "21 20 10 00"], ["04", "00"], "Notice the fixed anchors before changing the branches."),
    (5, "Moss and marble", ["40 30 20 21 22 12 11 01 00", "22 23 33 34 24 14 04"], ["00", "04"], "Build a continuous path, one calm turn at a time."),
    (5, "Three wishes", ["40 41 42 32 22 12 02 03 04", "22 21 11 10 00", "32 33 34 24 14"], ["04", "00", "14"], "Three flowers are waiting. Each needs a connected path to the source."),
    (5, "Orchard lights", ["40 30 31 21 11 01 02 03 04", "21 22 23 33 34 24 14", "31 32 42 43 44"], ["04", "14", "44"], "Plan the branches together. A turn can help one path and change another."),
    (5, "Little sanctuary", ["40 41 31 21 20 10 00", "21 22 12 02 03 04", "22 23 33 34 24 14", "31 32 42 43 44"], ["00", "04", "14", "44"], "Four flowers share this garden. Take a hint whenever you want."),
    (5, "After the rain", ["40 30 20 21 11 12 02 03 04", "21 22 23 13 14 24 34 44", "22 32 31 41 42 43", "20 10 00"], ["04", "44", "43", "00"], "Use the locked connections as guides, then join the remaining paths."),
    (5, "A garden in bloom", ["40 30 20 10 11 12 02 03 04", "12 22 21 31 32 33 23 24 14", "33 43 44 34", "11 01 00"], ["04", "14", "34", "00"], "Bring light to the whole garden. You can replay any garden from the level menu."),
]


def rotate(mask, turns):
    for _ in range(turns % 4):
        mask = ((mask << 1) & 15) | (mask >> 3)
    return mask


def position(code, size):
    return int(code[0]) * size + int(code[1])


def lit_cells(level, rotations):
    cells, size = level["cells"], level["size"]
    active = {i: rotate(cell["ports"], rotations[i]) for i, cell in enumerate(cells)}
    source = next(i for i, cell in enumerate(cells) if cell["kind"] == "source")
    reached, queue = {source}, deque([source])
    while queue:
        index = queue.popleft()
        row, col = divmod(index, size)
        for dr, dc, port, opposite in DIRECTIONS:
            nr, nc = row + dr, col + dc
            if not (0 <= nr < size and 0 <= nc < size):
                continue
            neighbor = nr * size + nc
            if active[index] & port and active[neighbor] & opposite and neighbor not in reached:
                reached.add(neighbor)
                queue.append(neighbor)
    return reached


def complete(level, rotations):
    reached = lit_cells(level, rotations)
    return all(i in reached for i, cell in enumerate(level["cells"]) if cell["kind"] == "flower")


def make_level(number, spec):
    size, name, route_strings, goal_codes, instruction = spec
    routes = [[position(code, size) for code in route.split()] for route in route_strings]
    source, goals = routes[0][0], {position(code, size) for code in goal_codes}
    ports = [0] * (size * size)
    for route in routes:
        for a, b in zip(route, route[1:]):
            ar, ac = divmod(a, size)
            br, bc = divmod(b, size)
            assert abs(ar - br) + abs(ac - bc) == 1, (number, a, b)
            for dr, dc, forward, reverse in DIRECTIONS:
                if (br - ar, bc - ac) == (dr, dc):
                    ports[a] |= forward
                    ports[b] |= reverse
    rng = random.Random(6019 + number * 97)
    cells = []
    for index, mask in enumerate(ports):
        kind = "source" if index == source else "flower" if index in goals else "relay" if mask else "empty"
        fixed = kind in ("source", "flower", "empty") or (number >= 7 and mask and (index + number) % 9 == 0)
        canonical, orientation = mask, 0
        for base in (1, 5, 3, 7, 15):
            candidates = [turn for turn in range(4) if rotate(base, turn) == mask]
            if candidates:
                canonical, orientation = base, candidates[0]
                break
        if kind == "empty" and number >= 13 and (index + number) % 3 == 0:
            kind = "blocked"
        cells.append({"kind": kind, "ports": canonical, "fixed": bool(fixed),
                      "start": orientation, "solution": orientation})
    # Extra connection tiles create choices in the larger gardens. Their supplied
    # orientations stay unchanged in hints; they are not required flower goals.
    if number >= 5:
        candidates = [i for i, cell in enumerate(cells) if cell["kind"] == "empty"]
        rng.shuffle(candidates)
        for index in candidates[: min(3, number // 5)]:
            cells[index].update(kind="relay", ports=rng.choice((3, 5)), fixed=False)
            cells[index]["start"] = cells[index]["solution"] = rng.randrange(4)
    level = {"id": number, "name": name, "size": size, "instruction": instruction, "cells": cells}
    solution = [cell["solution"] for cell in cells]
    assert complete(level, solution), f"Garden {number} has an invalid supplied solution"
    for attempt in range(100):
        for index, cell in enumerate(cells):
            if not cell["fixed"] and ports[index] and cell["ports"] != 15:
                cell["start"] = (cell["solution"] + rng.choice((1, 2, 3))) % 4
        if not complete(level, [cell["start"] for cell in cells]):
            break
    else:
        raise AssertionError(f"Garden {number} could not be scrambled")
    reference_moves = 0
    for cell in cells:
        target = rotate(cell["ports"], cell["solution"])
        reference_moves += next(turn for turn in range(4) if rotate(cell["ports"], cell["start"] + turn) == target)
    level["referenceMoves"] = reference_moves
    return level


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path, default=Path(__file__).resolve().parents[1] / "app/src/main/assets/gardens.json")
    args = parser.parse_args()
    levels = [make_level(i + 1, spec) for i, spec in enumerate(GARDENS)]
    assert len(levels) == 20
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps({"schemaVersion": 1, "levels": levels}, indent=2) + "\n")
    print(f"Validated {len(levels)} designed gardens: every initial state unsolved, every supplied solution complete.")
    print(f"Saved {args.output}")


if __name__ == "__main__":
    main()
