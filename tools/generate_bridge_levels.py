#!/usr/bin/env python3
"""Adapt Nodulus's MIT-licensed curated puzzles and verify exact legal solutions."""
import collections
import functools
import json
from pathlib import Path
import subprocess
import yaml

ROOT = Path(__file__).resolve().parents[1]
REFERENCE = ROOT / ".scratch/reference/nodulus"
DIRECTIONS = {"Right": (1, 0), "Left": (-1, 0), "Up": (0, 1), "Down": (0, -1)}


def convert(number, original):
    points = [tuple(point) for point in original["nodes"]]
    index = {point: i for i, point in enumerate(points)}
    pairs = set()
    for axis in (0, 1):
        groups = collections.defaultdict(list)
        for i, point in enumerate(points):
            groups[point[1-axis]].append(i)
        for group in groups.values():
            group.sort(key=lambda i: points[i][axis])
            for a, b in zip(group, group[1:]):
                if abs(points[a][axis] - points[b][axis]) < 10:
                    pairs.add(tuple(sorted((a, b))))
    fields = []
    interiors = []
    for a, b in sorted(pairs):
        ax, ay = points[a]; bx, by = points[b]
        length = abs(ax-bx) + abs(ay-by)
        dx = (bx > ax) - (bx < ax); dy = (by > ay) - (by < ay)
        interiors.append({(ax+dx*k, ay+dy*k) for k in range(1, length)})
        fields.append({"id": len(fields), "a": a, "b": b, "length": length})
    for i, field in enumerate(fields):
        field["conflicts"] = [j for j in range(len(fields)) if j != i and interiors[i] & interiors[j]]
    bridges = []
    for arc in original["arcs"]:
        parent = tuple(arc["parent"]); direction = DIRECTIONS[arc["direction"]]
        candidates = []
        for field in fields:
            if index[parent] not in (field["a"], field["b"]):
                continue
            other = field["b"] if field["a"] == index[parent] else field["a"]
            delta = (points[other][0]-parent[0], points[other][1]-parent[1])
            if (delta[0]*direction[0] + delta[1]*direction[1]) > 0:
                candidates.append(field)
        assert len(candidates) == 1, (number, arc)
        field = candidates[0]
        bridges.append({"id": len(bridges), "length": field["length"], "initialField": field["id"]})
    start = index[tuple(original.get("startNode", points[0]))]
    goal = index[tuple(original.get("finalNode", points[-1]))]
    assert original.get("startPull") in (None, "None")
    instructions = [
        "Pinch the bright handle to lift the bridge. Drop it on the green guide to the right, or tap that guide.",
        "Carry the light around the bend. Choose a glowing hinge, lift the bridge, and find a matching gap.",
        "Several bridges are waiting in the garden. Connect their stones to bring them within reach.",
        "Short and long bridges fit different gaps. A bridge keeps its length when you carry it.",
    ]
    level = {"id": number, "name": original["name"], "instruction": instructions[number-1] if number <= 4 else
             "Move the light through connected stones. Carry bridges to matching gaps and reach the flower.",
             "nodes": [{"id": i, "x": p[0], "y": p[1], "goal": i == goal} for i, p in enumerate(points)],
             "fields": fields, "bridges": bridges, "startNode": start, "goalNodes": [goal],
             "reference": {"project": "Hyperparticle/nodulus", "level": original["name"], "license": "MIT"}}
    return level


def solve(level):
    fields = level["fields"]; bridges = level["bridges"]
    initial = tuple(b["initialField"] for b in bridges)
    lengths = tuple(b["length"] for b in bridges)
    end_masks = tuple((1 << f["a"]) | (1 << f["b"]) for f in fields)
    conflict_masks = tuple(sum(1 << j for j in f["conflicts"]) for f in fields)
    matches = {length: [f["id"] for f in fields if f["length"] == length] for length in set(lengths)}
    groups = [[i for i, value in enumerate(lengths) if value == length] for length in sorted(set(lengths))]

    @functools.lru_cache(maxsize=200000)
    def reach(positions, root):
        mask = 1 << root
        while True:
            old = mask
            for field in positions:
                if field >= 0 and mask & end_masks[field]:
                    mask |= end_masks[field]
            if mask == old:
                return mask

    def key(positions, root):
        mask = reach(positions, root)
        canonical = (mask & -mask).bit_length()-1
        return tuple(value for group in groups for value in sorted(positions[i] for i in group)) + (canonical,)

    for i, field in enumerate(initial):
        assert fields[field]["length"] == lengths[i]
        assert not any(other in fields[field]["conflicts"] for other in initial if other != field)
    assert len(set(initial)) == len(initial)
    assert not reach(initial, level["startNode"]) & (1 << level["goalNodes"][0])
    first = key(initial, level["startNode"])
    previous = {first: (None, None)}
    states = {first: (initial, level["startNode"])}
    queue = collections.deque([first])
    visited = 0
    while queue:
        current = queue.popleft(); positions, root = states[current]; visited += 1
        mask = reach(positions, root)
        if mask & (1 << level["goalNodes"][0]):
            result = []
            while previous[current][0] is not None:
                parent, action = previous[current]; result.append(action); current = parent
            return result[::-1], visited
        for bridge_id, original_field in enumerate(positions):
            if not mask & end_masks[original_field]:
                continue
            lifted = list(positions); lifted[bridge_id] = -1; lifted = tuple(lifted)
            occupied = sum(1 << f for f in lifted if f >= 0)
            seen_islands = set()
            for anchor in (fields[original_field]["a"], fields[original_field]["b"]):
                island = reach(lifted, anchor)
                if island in seen_islands:
                    continue
                seen_islands.add(island)
                for destination in matches[lengths[bridge_id]]:
                    if destination == original_field or occupied & (1 << destination):
                        continue
                    if occupied & conflict_masks[destination] or not island & end_masks[destination]:
                        continue
                    updated = list(positions); updated[bridge_id] = destination; updated = tuple(updated)
                    new_root = fields[destination]["a"]
                    next_key = key(updated, new_root)
                    if next_key in previous:
                        continue
                    previous[next_key] = (current, {"bridge": bridge_id, "anchor": anchor, "field": destination})
                    states[next_key] = (updated, new_root); queue.append(next_key)
        if visited % 20000 == 0:
            print("Garden", level["id"], "searched", visited, "states", flush=True)
        if visited > 1500000:
            raise RuntimeError("Search budget exceeded for garden " + str(level["id"]))
    raise RuntimeError("No solution for garden " + str(level["id"]))


def main():
    originals = yaml.safe_load((REFERENCE / "Assets/Resources/Levels/BeginnerLevels.yaml").read_text())["levels"][:20]
    levels = []
    for number, original in enumerate(originals, 1):
        level = convert(number, original); solution, visited = solve(level)
        level["solution"] = solution; level["referenceMoves"] = len(solution)
        levels.append(level)
        print("Verified garden", number, level["name"], "moves", len(solution), "states", visited, flush=True)
    commit = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=REFERENCE, text=True).strip()
    data = {"schemaVersion": 2, "rules": "light-bridges", "attribution": {
        "project": "Nodulus", "author": "Dan Kondratyuk", "license": "MIT",
        "url": "https://github.com/Hyperparticle/nodulus", "commit": commit}, "levels": levels}
    for path in (ROOT / "app/src/main/assets/gardens.json", ROOT / "design/assets/gardens.json"):
        path.write_text(json.dumps(data, indent=2) + "\n")
    print("Pools:", {"nodes": max(len(l["nodes"]) for l in levels), "bridges": max(len(l["bridges"]) for l in levels),
                     "fields": max(len(l["fields"]) for l in levels)}, flush=True)


if __name__ == "__main__":
    main()
