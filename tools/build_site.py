#!/usr/bin/env python3
"""Builds the shareable web version of the family tree.

Reads the one source of truth, app/src/main/assets/family.json, works out
where everybody sits using the same rules as the TV app's Layout.kt, strips
living people back to what is safe to put on a page other people will open,
and writes docs/family.json for docs/index.html to draw.

Run it after any change to family.json:

    python3 tools/build_site.py

Living people are the point of the stripping step. On a page that gets shared
around a family they keep their name, where they are from and how they are
related, and lose anything dated: birth years, marriage dates, arrival dates.
If a fact about a living person mentions a year or a month, it does not go on
the site. Nothing here ever carries a document or case number.
"""

import json
import itertools
import os
import random
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(HERE)
SOURCE = os.path.join(REPO, "app", "src", "main", "assets", "family.json")
OUT = os.path.join(REPO, "docs", "family.json")

ROOT = "me"
SIDE_BY_SIDE = 0.95
GAP = 0.5
ORDERING_PASSES = 30
SWAP_PASSES = 12
SIBLING_WEIGHT = 0.8
REACH_WEIGHT = 0.4
LINE_WEIGHT = 1.0
ELBOW_WEIGHT = 0
ELBOW_SEATS = 3
PIECES_ALLOWED = 2
SPLIT_DEPTH = 4
ELBOW_OK = 4
RUN_PASSES = 8
REACH_FREE = 3.0
NUDGE_PASSES = 40

YEAR = re.compile(r"\b(1[6-9]\d\d|20\d\d)\b")
MONTH = re.compile(
    r"\b(january|february|march|april|may|june|july|august|september|october|november|december)\b",
    re.I,
)


def dated(text):
    """Would this sentence tell a stranger when something happened?"""
    return bool(YEAR.search(text) or MONTH.search(text))


# Where the family has lived. Only places the archive actually records for a
# person appear here; nothing is guessed from a surname or a region.
WHERE = {
    "Odessa":        (46.48, 30.72, "Odesa, Ukraine"),
    "Tula":          (54.20, 37.62, "Tula, Russia"),
    "Yelnya":        (54.58, 33.18, "Yelnya, Smolensk oblast, Russia"),
    "Dzygovka":      (48.45, 28.27, "Dzyhivka, Vinnytsia oblast, Ukraine"),
    "Kremenchuk":    (49.07, 33.42, "Kremenchuk, Poltava oblast, Ukraine"),
    "Yevpatoria":    (45.19, 33.37, "Yevpatoria, Crimea"),
    "Chernivtsi":    (48.29, 25.94, "Chernivtsi, Ukraine"),
    "Korosten":      (50.95, 28.65, "Korosten, Zhytomyr region, Ukraine"),
    "Kamenny Brod":  (50.42, 27.83, "Kamianyi Brid, Zhytomyr region, Ukraine"),
    "Zhytomyr":      (50.25, 28.66, "Zhytomyr, Ukraine"),
    "Yampol":        (48.24, 28.28, "Yampil, Vinnytsia oblast, Ukraine"),
    "Polotsk":       (55.49, 28.80, "Polatsk, Belarus"),
    "Vitebsk":       (55.19, 30.20, "Vitsebsk, Belarus"),
    "Pskov":         (57.82, 28.33, "Pskov, Russia"),
    "Marksshtadt":   (51.71, 46.75, "Marks, Saratov oblast, Russia"),
    "Dushanbe":      (38.56, 68.79, "Dushanbe, Tajikistan"),
    "Tashkent":      (41.30, 69.24, "Tashkent, Uzbekistan"),
    "Berdichev":     (49.90, 28.60, "Berdychiv, Ukraine"),
    "Kishinev":      (47.01, 28.86, "Chisinau, Moldova"),
    "Criuleni":      (47.21, 29.16, "Criuleni, Moldova"),
    "Bershad":       (48.37, 29.53, "Bershad, Ukraine"),
    "Tulchin":       (48.68, 28.85, "Tulchyn, Ukraine"),
    "Shepetovka":    (50.18, 27.07, "Shepetivka, Ukraine"),
    "Ternovka":      (48.53, 29.97, "Ternivka, Ukraine"),
    "Velizh":        (55.60, 31.20, "Velizh, Russia"),
    "Brooklyn":      (40.65, -73.95, "Brooklyn, New York"),
    "Staten Island": (40.58, -74.15, "Staten Island, New York"),
    "New York":      (40.71, -74.01, "New York"),
    "Siberia":       (56.00, 85.00, "Siberia, where exactly is not known"),
}


def main(subset=None, write=True, start=0):
    """Lay the family out, either all of it or just the people named.

    Every view used to share one arrangement and simply fade out whoever was
    not wanted, so picking a side of the family left it spread across the
    full width of the tree with greyed-out strangers standing in all the
    gaps, crossed by all the same lines. No view was ever simpler than the
    whole thing. A side laid out on its own is a third fewer people and a
    fraction of the crossings.
    """
    data = json.load(open(SOURCE, encoding="utf-8"))
    people = data["people"]
    if subset is not None:
        people = [p for p in people if p["id"] in subset]
    # A side is a third to a half of the tree, so the same search can afford
    # to run several times longer on it and still finish in a moment.
    # Running the passes longer does nothing: they stop as soon as a round
    # moves nothing, and the search is sitting in a local best. Starting it
    # from a different place is what helps, so ties in the opening order are
    # broken by a shuffle that `start` seeds. Seeded, so a given start always
    # gives the same drawing and the published page stays reproducible.
    jog = random.Random(start)
    by_id = {p["id"]: p for p in people}

    def parents(i):
        p = by_id[i]
        return [x for x in (p.get("father"), p.get("mother")) if x in by_id]

    def children(i):
        return [q["id"] for q in people if q.get("father") == i or q.get("mother") == i]

    def partners(i):
        return [s for s in by_id[i].get("spouses", []) if s in by_id]

    def siblings(i):
        p = by_id[i]
        named = [s for s in p.get("siblingsNamed", []) if s in by_id]
        shared = [
            q["id"] for q in people
            if q["id"] != i and (
                (p.get("father") and q.get("father") == p.get("father")) or
                (p.get("mother") and q.get("mother") == p.get("mother"))
            )
        ]
        return list(dict.fromkeys(shared + named))

    # Generations, counted back from Maximilian, exactly as the app does it.
    gen = {ROOT: 0}
    level, depth = [ROOT], 0
    while level and depth < 12:
        for i in level:
            for j in partners(i) + siblings(i):
                gen.setdefault(j, depth)
        wide = list(dict.fromkeys(level + [s for i in level for s in partners(i)]))
        up = [j for i in wide for j in parents(i) if j not in gen]
        depth += 1
        for j in up:
            gen[j] = depth
        level = up
    for _ in range(12):
        for q in people:
            if q["id"] in gen:
                continue
            above = [gen[x] for x in parents(q["id"]) if x in gen]
            if above:
                gen[q["id"]] = above[0] - 1
        for q in people:
            if q["id"] in gen:
                continue
            below = [gen[k] for k in children(q["id"]) if k in gen]
            if below:
                gen[q["id"]] = below[0] + 1
        for q in people:
            if q["id"] in gen:
                continue
            beside = [
                gen[x] for x in
                q.get("spouses", []) + q.get("siblingsNamed", []) + q.get("relatives", [])
                if x in gen
            ]
            if beside:
                gen[q["id"]] = beside[0]
    for q in people:
        gen.setdefault(q["id"], 0)

    # Couples sit together and move together.
    unit, units = {}, []
    for p in people:
        i = p["id"]
        if i in unit:
            continue
        mate = [s for s in partners(i) if s not in unit][:1]
        members = [i] + mate
        units.append(members)
        for m in members:
            unit[m] = len(units) - 1

    # Which family someone belongs to: walk out from Maximilian and from
    # Angelica at once, and whoever reaches a person first claims them. His
    # side goes left of the middle, hers right.
    mate = next((s for s in partners(ROOT)), None)
    side = {ROOT: -1}
    if mate:
        side[mate] = 1
    queue = [ROOT] + ([mate] if mate else [])
    while queue:
        here = queue.pop(0)
        near = (parents(here) + children(here) + partners(here) + siblings(here) +
                [r for r in by_id[here].get("relatives", []) if r in by_id])
        for q in near:
            if q not in side:
                side[q] = side[here]
                queue.append(q)
    for p in people:
        side.setdefault(p["id"], -1)

    root_unit = unit[ROOT]
    width = {u: 1.0 + SIDE_BY_SIDE * (len(m) - 1) for u, m in enumerate(units)}

    def unit_side(u):
        if u == root_unit:
            return 0
        return 1 if sum(side[m] for m in units[u]) > 0 else -1

    rows = {}
    # Which of the family's main lines a person belongs to, and how far down it
    # they sit. The first step out of the root couple names the line: everyone
    # reached through Valentina is a Krivosheyev, everyone through Zhanna a
    # Rusovskiy, and so on. Within a line, the step count is how many hops of
    # blood or marriage separate them from Maximilian and Angelica.
    #
    # Crossing counts alone cannot see any of this, which is how a cousin seven
    # steps away ends up standing at Maximilian's elbow while a first cousin
    # sits at the far end of the same line.
    line_of, steps_of = {}, {}
    seeds = [ROOT] + ([mate] if mate else [])
    for i in seeds:
        steps_of[i] = 0
    frontier, step = list(seeds), 0
    while frontier:
        step += 1
        nxt = []
        for i in frontier:
            # A cousin branch that leaves the trunk far from the couple starts
            # a line of its own. Going up to an ancestor and then sideways to
            # their brother or sister is how such a branch departs, so that is
            # where the line is cut. Only when it departs deep, though:
            # cutting at every sibling step, which was tried, shatters the
            # near family into a dozen tiny lines and the drawing falls apart.
            # Cutting nowhere is what left the Vekslers on Maximilian's
            # father's line, ranked as close to the middle as he is, standing
            # at his elbow in the couple's own row.
            for j, sideways in ([(j, False) for j in parents(i)]
                                + [(j, False) for j in children(i)]
                                + [(j, False) for j in partners(i)]
                                + [(j, True) for j in siblings(i)]):
                if j in steps_of:
                    continue
                steps_of[j] = step
                # Never cut the line at a brother or sister whose own parents
                # nobody has named. That sideways step is their only tie to
                # the rest of the family, and a branch is laid outside the
                # whole of the line it leaves, so cutting there is what put
                # Tsilya's family a dozen columns from her brother Grigory
                # with another family standing in between.
                rooted = any(by_id[j].get(k) in by_id for k in ("father", "mother"))
                fresh = step == 1 or (sideways and step >= SPLIT_DEPTH and rooted)
                line_of[j] = j if fresh else line_of.get(i)
                nxt.append(j)
        frontier = nxt
    # A unit takes the line and the step count of whichever member is closest,
    # so a spouse married in is placed by the relative they came with.
    unit_line, unit_steps, unit_near = {}, {}, {}
    for u, members in enumerate(units):
        best = min(members, key=lambda m: steps_of.get(m, 10 ** 6))
        unit_line[u] = line_of.get(best)
        unit_steps[u] = steps_of.get(best, 10 ** 6)
        # Two first cousins are the same distance away and the drawing has no
        # way to prefer one. Where Maximilian has said which of them he is
        # actually closer to, that settles the tie and nothing else; it never
        # moves anyone past a nearer relative.
        unit_near[u] = 0 if any(by_id[m].get("near") for m in members) else 1

    for u, members in enumerate(units):
        rows.setdefault(max(gen[m] for m in members), []).append(u)
    order = sorted(rows, reverse=True)          # oldest generation first
    up_of = {u: list(dict.fromkeys([unit[x] for m in units[u] for x in parents(m)]))
             for u in range(len(units))}
    down_of = {u: list(dict.fromkeys([unit[k] for m in units[u] for k in children(m)]))
               for u in range(len(units))}
    # Grouping on the family a person is coloured by, instead of on this
    # walk, was built and measured and deliberately not kept. It works on its
    # own terms: colour switches fall from 46 to 31, against a floor of 28,
    # most rows come out as single blocks, long lines halve from 30 to 15 and
    # Tsilya closes to 2.45 columns. The reason it is not here is that a
    # married couple can only stand in one family's block, so the other
    # partner is pulled away from their own people: Rita ends up eight people
    # from her sister Zoya, and in a near variant Alla's father ended up 23
    # columns from her. Asked to choose, Maximilian kept sisters together.
    # It also cost 12 crossings and took the worst sweep from 11.9 to 14.3.
    #
    # What remains is not a bug to chase. Every stray colour in the drawing is
    # a married-in spouse standing beside their partner, Maximilian's own
    # parents among them, and two families meeting at a marriage is what a
    # family tree is.
    # Rank the family's lines by how close they come to the couple, so the
    # nearest line sits against the middle and the most distant out at the
    # edge. Ties break on the name, so the drawing is stable between builds.
    line_rank = {ln: i + 1 for i, ln in enumerate(sorted(
        {unit_line[u] for u in range(len(units))} - {None},
        key=lambda ln: (min(unit_steps[u] for u in range(len(units))
                            if unit_line[u] == ln), ln)))}
    line_rank[None] = 0

    shake = {u: jog.random() for u in range(len(units))} if start else {
        u: 0 for u in range(len(units))}

    # Within one line, keep each family together. Isaak is the only Gendler
    # among the Skralivetskys and Sharkanskys, all of them the same distance
    # out along the same line, so nothing ordered him against them and he
    # was dropped in the middle of their row with his one line to his
    # daughter cutting back across them. This is only a tie-break inside a
    # line, not the line grouping itself: replacing that was tried, and it
    # carried Rita off to her husband's family away from her sister.
    unit_branch = {}
    for u in range(len(units)):
        best = min(units[u], key=lambda m: steps_of.get(m, 10 ** 6))
        unit_branch[u] = by_id[best].get("branch")
    fam_rank = {}
    for u in range(len(units)):
        k = (unit_line[u], unit_branch[u])
        fam_rank[k] = min(fam_rank.get(k, 10 ** 6), unit_steps[u])
    fam_order = {k: i for i, k in enumerate(
        sorted(fam_rank, key=lambda k: (fam_rank[k], str(k))))}

    def fam(u):
        return fam_order[(unit_line[u], unit_branch[u])]

    def line_key(u):
        """Where a unit belongs: its line first, then its depth along it.

        Mirrored on the left, because pack() lays a row out from the middle
        outwards in both directions, so the last unit of the left half is the
        one touching the couple. Sorting both halves the same way put the
        closest relatives furthest out on the left, which is how Maximilian's
        own parents ended up sixteen columns from him.
        """
        flip = -1 if unit_side(u) < 0 else 1
        return (flip * line_rank[unit_line[u]], flip * unit_steps[u],
                flip * fam(u), flip * unit_near[u], shake[u], u)

    # Seed every row with the lines in that order and, inside each line, the
    # closest relatives first. Starting here matters more than it looks: the
    # optimiser below only improves locally, and it is never allowed to move
    # anyone out of their own line, so this is the structure it works within
    # rather than something it can quietly undo.
    for g in rows:
        rows[g].sort(key=line_key)

    x = {}

    def pack(g):
        line = rows[g]
        left = [u for u in line if unit_side(u) < 0]
        right = [u for u in line if unit_side(u) > 0]
        has_root = root_unit in line
        if has_root:
            x[root_unit] = -width[root_unit] / 2
        cursor = x[root_unit] - GAP if has_root else -GAP / 2
        for u in reversed(left):
            x[u] = cursor - width[u]
            cursor = x[u] - GAP
        cursor = x[root_unit] + width[root_unit] + GAP if has_root else GAP / 2
        for u in right:
            x[u] = cursor
            cursor += width[u] + GAP
        rows[g] = left + ([root_unit] if has_root else []) + right

    unit_row = {}
    for g, us in rows.items():
        for u in us:
            unit_row[u] = g

    def middle(u):
        return x[u] + width[u] / 2

    def average(u, which):
        seen = [middle(o) for o in which if o in x]
        return sum(seen) / len(seen) if seen else None

    # How many parent lines cross each other, counted on the orderings alone.
    # This is what makes a tree look woven, so it is what we minimise.
    def seat(i):
        """Where one person stands, not the middle of the pair they are in.

        Counting crossings between whole units meant a couple could be turned
        round with no effect on the score at all, because both partners
        reported the same position. So nothing could ever notice that Iosif
        was standing on the far side of his wife from his own sister, and
        turning the pair round was not a move the search could even weigh.
        """
        u = unit[i]
        return x[u] + units[u].index(i) * SIDE_BY_SIDE

    def crossings_between(older, younger):
        up = {u for u in rows[older]}
        es = []
        for u in rows[younger]:
            for child in units[u]:
                for p in parents(child):
                    if unit.get(p) in up and u in x and unit[p] in x:
                        es.append((seat(p), seat(child)))
        c = 0
        for i in range(len(es)):
            ai, bi = es[i]
            for j in range(i + 1, len(es)):
                aj, bj = es[j]
                if (ai - aj) * (bi - bj) < 0:
                    c += 1
        return c

    def total_crossings():
        return sum(crossings_between(order[i], order[i + 1]) for i in range(len(order) - 1))

    def sibling_spread():
        """How far apart a set of brothers and sisters is spread.

        This is what actually makes a tree look woven. Two sisters at
        opposite ends of a row drag two long lines out of the same parents
        and across everything in between.
        """
        # Measured between the pairs the children stand in, not between the
        # children themselves. Per person was tried: it changed not one
        # position and made the build six times slower, because a brother and
        # sister each standing beside their own husband or wife is already
        # what the unit centres say.
        out = 0.0
        for u in range(len(units)):
            kids = [middle(k) for k in down_of[u] if k in x]
            if len(kids) > 1:
                out += max(kids) - min(kids) - SIDE_BY_SIDE * (len(kids) - 1)
        return out

    def line_disorder():
        """How wrongly each family line is ordered along itself.

        Only units of the same line are ever compared, which is what makes this
        cheap to satisfy. Comparing everyone with everyone, which was tried,
        pits closeness against the crossing count for every column and loses;
        asking only that one line runs in order from the middle outwards is
        nearly free, because the crossing count mostly does not care which way
        round a line's own members sit.

        Each pair counts by how big the mistake is rather than simply that one
        was made, so a cousin seven steps out standing inside a first cousin
        weighs more than two fourth cousins in the wrong order.
        """
        if root_unit not in x:
            return 0
        here = middle(root_unit)
        bad = 0
        for g in rows:
            groups = {}
            for u in rows[g]:
                if u == root_unit or u not in x or unit_line[u] is None:
                    continue
                groups.setdefault(unit_line[u], []).append(u)
            for members in groups.values():
                pts = sorted((abs(middle(u) - here), unit_steps[u]) for u in members)
                bad += sum(pts[a][1] - pts[b][1]
                           for a in range(len(pts)) for b in range(a + 1, len(pts))
                           if pts[a][1] > pts[b][1])
        return bad

    def elbow_disorder():
        """Distant relatives sitting in the seats right beside the couple.

        Scoring the whole row by depth, which was tried, does fix the elbow
        but pays far too much for it: it has an opinion about every pair of
        people in every row, and the drawing has to bend all over to satisfy
        it. The actual complaint is narrow. It is about the handful of seats
        either side of Maximilian and Angelica, which is all anyone reads as
        "who is close to them". So only those are scored, and only for being
        further away than a first cousin.
        """
        if root_unit not in x:
            return 0
        here = middle(root_unit)
        bad = 0
        for g in rows:
            for side in (-1, 1):
                near = sorted((abs(middle(u) - here), unit_steps[u])
                              for u in rows[g]
                              if u != root_unit and u in x
                              and unit_side(u) == side
                              and unit_steps[u] < 10 ** 6)
                for _, steps in near[:ELBOW_SEATS]:
                    bad += max(0, steps - ELBOW_OK)
        return bad

    def parent_reach():
        """How far a child sits from its own parents.

        Sibling spread misses the single child placed six columns off its
        parents: one child cannot be spread, but it still drags one long
        line across the whole drawing. Only the excess over a few columns
        counts, because short hops are what a tree is made of, and
        penalising every edge equally was tried and made the weave worse.
        """
        out = 0.0
        for u in range(len(units)):
            if u not in x:
                continue
            here = middle(u)
            for k in down_of[u]:
                if k in x:
                    out += max(0.0, abs(middle(k) - here) - REACH_FREE)
        return out

    # A tree reads badly for three reasons: lines that cross, families torn
    # apart across the row, and children stranded far from their parents.
    def cost():
        return (total_crossings()
                + SIBLING_WEIGHT * sibling_spread()
                + REACH_WEIGHT * parent_reach()
                + LINE_WEIGHT * line_disorder()
                + ELBOW_WEIGHT * elbow_disorder())

    def snapshot():
        return {g: list(rows[g]) for g in rows}

    def restore(snap):
        for g in snap:
            rows[g] = list(snap[g])

    def reorder(g, key):
        """Sort a row by key, within the family lines rather than across them.

        The line comes first and the key only decides the order inside it. Left
        to itself this pass sorts whole rows by where the parents sit, which
        reads well line by line and yet shuffles the lines themselves into a
        different order in every row, so a reader following one family down the
        page keeps losing it. Sorting inside each line costs a few crossings and
        buys a tree that can actually be followed.
        """
        def rank(u, flip):
            # Depth decides the order inside a line and the parents' position
            # only breaks ties. The other way round, which was tried first,
            # leaves depth as a tiebreak that almost never gets consulted, and
            # the most distant cousin keeps drifting back to the middle.
            #
            # Line and depth flip on the left half so both halves run from
            # close to distant as they leave the middle. The parents' position
            # does not flip: it is a real coordinate, and larger always means
            # further right.
            return (flip * line_rank[unit_line[u]], flip * unit_steps[u],
                    flip * fam(u), flip * unit_near[u], key[u], u)
        left = sorted([u for u in rows[g] if unit_side(u) < 0],
                      key=lambda u: rank(u, -1))
        right = sorted([u for u in rows[g] if unit_side(u) > 0],
                       key=lambda u: rank(u, 1))
        has_root = root_unit in rows[g]
        rows[g] = left + ([root_unit] if has_root else []) + right

    for g in order:
        pack(g)

    best, best_cost = snapshot(), cost()
    for turn in range(ORDERING_PASSES):
        down = turn % 2 == 1
        use_median = turn % 4 >= 2
        for g in (order if down else order[::-1]):
            key = {}
            for u in rows[g]:
                near = down_of[u] if down else up_of[u]
                far = up_of[u] if down else down_of[u]
                seen = [middle(o) for o in near if o in x] or [middle(o) for o in far if o in x]
                if not seen:
                    key[u] = middle(u)
                elif use_median:
                    seen.sort()
                    key[u] = seen[len(seen) // 2]
                else:
                    key[u] = sum(seen) / len(seen)
            reorder(g, key)
            pack(g)
        here = cost()
        if here < best_cost:
            best, best_cost = snapshot(), here

    # Then try swapping neighbours. Cheap, and it catches what the averages miss.
    restore(best)
    for g in order:
        pack(g)
    # Swapping neighbours is not enough: a sister stranded eight places away
    # needs to travel the whole distance in one go, and every single step of
    # that journey scores worse than staying put. So try every landing spot.
    for _ in range(SWAP_PASSES):
        moved = False
        for g in order:
            line = rows[g]
            for i in range(len(line)):
                u = line[i]
                if u == root_unit:
                    continue
                # Only inside its own family line. Letting a unit land
                # anywhere is what lets lines interleave, and an interleaved
                # tree is unreadable however few lines it crosses.
                spots_here = [j for j in range(len(line))
                              if j != i and line[j] != root_unit
                              and unit_side(line[j]) == unit_side(u)
                              and unit_line[line[j]] == unit_line[u]]
                for j in spots_here:
                    trial = list(line)
                    trial.pop(i)
                    trial.insert(j, u)
                    rows[g] = trial
                    pack(g)
                    here = cost()
                    if here < best_cost - 1e-9:
                        best_cost, moved, line = here, True, trial
                        break
                    rows[g] = line
                    pack(g)
        if not moved:
            break
    def runs_of(line):
        """The row cut into unbroken stretches of one family line per side."""
        out, i = [], 0
        while i < len(line):
            j = i
            while (j + 1 < len(line)
                   and line[j + 1] != root_unit and line[i] != root_unit
                   and unit_line[line[j + 1]] == unit_line[line[i]]
                   and unit_side(line[j + 1]) == unit_side(line[i])):
                j += 1
            out.append(line[i:j + 1])
            i = j + 1
        return out

    for _ in range(RUN_PASSES):
        moved = False
        for g in order:
            blocks = runs_of(rows[g])
            for b in range(len(blocks)):
                run = blocks[b]
                if run == [root_unit] or unit_line[run[0]] is None:
                    continue
                rest = [blk for k, blk in enumerate(blocks) if k != b]
                for at in range(len(rest) + 1):
                    # Only among blocks on the same side, and never across the
                    # couple, who hold the middle of the drawing.
                    nxt = rest[:at] + [run] + rest[at:]
                    trial = [u for blk in nxt for u in blk]
                    if [unit_side(u) for u in trial] != sorted(
                            unit_side(u) for u in trial):
                        continue
                    before = list(rows[g])
                    rows[g] = trial
                    pack(g)
                    if cost() < best_cost - 1e-9:
                        best_cost, moved = cost(), True
                        blocks = runs_of(rows[g])
                        break
                    rows[g] = before
                    pack(g)
        if not moved:
            break

    # A unit standing at the end of its line's stretch may step across to
    # another stretch's edge. Isaak is the only Gendler among the
    # Sharkanskys, on the same line and the same distance out, and the
    # passes had slid the Skralivetskys in between him and his daughter.
    # He could not get past them: a unit was only ever allowed to move
    # within its own stretch. Taking one off the end splits nothing, and
    # landing on an edge splits nothing, so the families stay whole.
    for _ in range(RUN_PASSES):
        moved = False
        for g in order:
            # Recomputed after every accepted move. Taking one unit out
            # changes which units are now at the ends, and working from a
            # list made before the move let a unit move out of the middle of
            # its stretch and split it in two.
            seen = set()
            while True:
                ends = []
                for run in runs_of(rows[g]):
                    if run == [root_unit] or unit_line[run[0]] is None:
                        continue
                    ends += [run[0]] if len(run) == 1 else [run[0], run[-1]]
                moving = next((u for u in ends if u not in seen), None)
                if moving is None:
                    break
                seen.add(moving)
                before = list(rows[g])
                rest = [u for u in rows[g] if u != moving]
                stops = [0] + [i for i in range(1, len(rest))
                               if unit_line[rest[i]] != unit_line[rest[i - 1]]] + [len(rest)]
                for at in stops:
                    trial = rest[:at] + [moving] + rest[at:]
                    if trial == before:
                        continue
                    if [unit_side(u) for u in trial] != sorted(
                            unit_side(u) for u in trial):
                        continue
                    rows[g] = trial
                    pack(g)
                    if cost() < best_cost - 1e-9:
                        best_cost, moved = cost(), True
                        break
                    rows[g] = before
                    pack(g)
        if not moved:
            break

    # A family stays in one piece along a row, with a small allowance.
    # Strict contiguity is what kept Isaak stuck: he is the only Gendler
    # among the Sharkanskys and getting him out from between them and his
    # daughter means his line is in two pieces for that row, by definition.
    # So one unit may step out where the cost says it should, and the drawing
    # is better for it, but only just: three times in the whole tree. The
    # allowance is checked rather than assumed, because without a bound this
    # is the loose end that lets every line weave again.
    for g in rows:
        here = [unit_line[u] for u in rows[g] if unit_line[u] is not None]
        pieces = sum(1 for a, b in zip(here, here[1:]) if a != b) + bool(here)
        if pieces - len(set(here)) > PIECES_ALLOWED:
            raise AssertionError(
                f"row {g}: families are in {pieces} pieces for {len(set(here))} "
                f"families, more than the {PIECES_ALLOWED} allowed")

    # Turn a pair round where it helps. A husband and wife stand side by
    # side and which of them is on which side is a free choice, so it should
    # go to whichever of them has more to reach on that side: Iosif stood
    # with his wife between him and his own sister for no reason but the
    # order their names happened to be in.
    for _ in range(RUN_PASSES):
        moved = False
        for u in range(len(units)):
            if len(units[u]) < 2 or u not in x:
                continue
            g = unit_row[u]
            units[u].reverse()
            pack(g)
            if cost() < best_cost - 1e-9:
                best_cost, moved = cost(), True
            else:
                units[u].reverse()
                pack(g)
        if not moved:
            break

    for g in order:
        pack(g)
    for turn in range(NUDGE_PASSES):
        for g in (order if turn % 2 else order[::-1]):
            line = rows[g]
            for i, u in enumerate(line):
                if u == root_unit:
                    continue
                want = average(u, up_of[u] + down_of[u])
                if want is None:
                    continue
                low = x[line[i - 1]] + width[line[i - 1]] + GAP if i > 0 else -1e9
                high = x[line[i + 1]] - GAP - width[u] if i < len(line) - 1 else 1e9
                if unit_side(u) < 0:
                    high = min(high, -GAP / 2 - width[u])
                else:
                    low = max(low, GAP / 2)
                if low <= high:
                    x[u] = min(max(want - width[u] / 2, low), high)

    shift = min(x.values())
    for u in x:
        x[u] -= shift
    row_of = {g: i for i, g in enumerate(order)}

    spots = {}
    for u, members in enumerate(units):
        for k, m in enumerate(members):
            spots[m] = (round(x[u] + k * SIDE_BY_SIDE, 3), row_of[max(gen[n] for n in members)])

    # What actually goes on the page.
    held_back = []
    out_people = []
    for p in people:
        i = p["id"]
        at = spots.get(i)
        if at is None:
            continue
        living = bool(p.get("living"))
        facts = list(p.get("facts") or [])
        # A face names a person far better than a date does, so photographs of
        # living people stay off the shared page along with their years.
        photo = p.get("photo") or ""
        # A face names a person far better than a date does, so photographs of
        # living people stay off the shared page, unless Max named that one
        # himself.
        if living and photo and not p.get("photoShared"):
            held_back.append(f"{p['name']}: photograph")
            photo = ""
        # Where a living person has been, above all in wartime, is their own
        # business. The map is about the ancestors.
        lived = [x for x in p.get("places", []) if x in WHERE]
        if living and lived:
            held_back.append(f"{p['name']}: places lived ({len(lived)})")
            lived = []
        years = p.get("years", "")
        if living:
            if years:
                held_back.append(f"{p['name']}: years")
            years = ""
            keep = [f for f in facts if not dated(f)]
            for f in facts:
                if dated(f):
                    held_back.append(f"{p['name']}: \"{f[:60]}\"")
            facts = keep
        out_people.append({
            "id": i,
            "name": p["name"],
            "branch": p.get("branch", "OTHER"),
            "living": living,
            "years": years,
            "place": p.get("place", ""),
            "places": lived,
            "side": "his" if side.get(i, -1) < 0 else "hers",
            "photo": photo,
            "facts": facts,
            "father": p.get("father"),
            "mother": p.get("mother"),
            "spouses": [s for s in p.get("spouses", []) if s in by_id],
            "siblings": siblings(i),
            "x": at[0],
            "row": at[1],
            "back": len(ancestors(i, parents)),
        })

    lines = []
    for p in people:
        i = p["id"]
        if i not in spots:
            continue
        for q in parents(i):
            lines.append({"from": q, "to": i, "kind": "parent"})
        for q in partners(i):
            if q in spots and i < q:
                # A marriage that ended is drawn differently from one that
                # holds. Whoever is listed first is the current spouse, so if
                # either side has the other further down their list, that
                # marriage is a former one.
                former = (q in by_id[i].get("spouses", [])[1:]
                          or i in by_id[q].get("spouses", [])[1:])
                lines.append({"from": i, "to": q,
                              "kind": "former" if former else "couple"})
        # Brothers and sisters named without their parents being known had no
        # line at all, which is how Tsilya's whole family came to sit off to
        # one side joined to nothing: her brother Grigory is the only link to
        # the rest of the tree and it was never drawn. Where the parents are
        # known the parent lines already join them, so this adds nothing.
        for q in by_id[i].get("siblingsNamed", []):
            if q in spots and i < q and not (set(parents(i)) & set(parents(q))):
                lines.append({"from": i, "to": q, "kind": "sibling"})

    # Brothers and sisters who do share parents were left to the two parent
    # lines meeting overhead, which is not what anyone looks at: Kirill and
    # Liza are brother and sister with nothing drawn between them. They are
    # joined along the row in the order they stand, so four of them make
    # three links rather than six.
    drawn = {(l["from"], l["to"]) for l in lines}
    for mum in people:
        kids = sorted((k for k in children(mum["id"]) if k in spots),
                      key=lambda k: spots[k][0])
        for a, b in zip(kids, kids[1:]):
            pair = tuple(sorted((a, b)))
            if pair not in drawn and spots[a][1] == spots[b][1]:
                drawn.add(pair)
                lines.append({"from": pair[0], "to": pair[1], "kind": "sibling"})
        for q in by_id[i].get("relatives", []):
            if q in spots and i < q:
                lines.append({"from": i, "to": q, "kind": "relative"})

    site = {
        "updated": data.get("updated", ""),
        "columns": round(max(v[0] for v in spots.values()) + 1, 3),
        "rows": len(order),
        "people": out_people,
        "lines": lines,
    }
    if not write:
        return site
    os.makedirs(os.path.dirname(OUT), exist_ok=True)

    # The map: who was where, and the places both families touched.
    at = {}
    for p in out_people:
        for name in p["places"]:
            spot = at.setdefault(name, {"name": name, "lat": WHERE[name][0],
                                        "lon": WHERE[name][1], "modern": WHERE[name][2],
                                        "his": [], "hers": []})
            spot["his" if p["side"] == "his" else "hers"].append(p["name"])
    places = sorted(at.values(), key=lambda s: -(len(s["his"]) + len(s["hers"])))
    for spot in places:
        spot["both"] = bool(spot["his"]) and bool(spot["hers"])
    shared = [s["name"] for s in places if s["both"]]
    with open(os.path.join(REPO, "docs", "places.json"), "w", encoding="utf-8") as f:
        json.dump({"updated": data.get("updated", ""), "places": places, "shared": shared},
                  f, ensure_ascii=False, separators=(",", ":"))
    print(f"{len(places)} places -> docs/places.json; "
          f"both families: {', '.join(shared) if shared else 'nowhere'}")

    print(f"{len(out_people)} people, {len(lines)} links, "
          f"{site['columns']} columns, {site['rows']} rows -> docs/family.json")
    print(f"{sum(1 for p in out_people if p['living'])} living, kept to name, place and relations")
    if held_back:
        print("held back from the shared page:")
        for h in held_back:
            print("  -", h)
    return site


def best(subset=None, tries=8):
    """The same layout from many starting points, keeping the fewest crossings.

    One run lands wherever the first arrangement leads it. The passes cannot
    climb out of that, however long they are given, because they stop the
    moment a round moves nothing. Twenty-odd starts cost a second or two
    between them and reliably find a better drawing than any one of them.
    """
    pick, score = None, None
    for start in range(tries):
        one = main(subset=subset, write=False, start=start)
        n = crossings_in(one)
        if score is None or n < score:
            pick, score = one, n
    return pick, score


def crossings_in(site):
    at = {p["id"]: (p["x"], p["row"]) for p in site["people"]}
    rows = {}
    for l in site["lines"]:
        if l["kind"] != "parent" or l["from"] not in at or l["to"] not in at:
            continue
        (x1, r1), (x2, r2) = at[l["from"]], at[l["to"]]
        if abs(r1 - r2) != 1:
            continue
        top = min(r1, r2)
        rows.setdefault(top, []).append((x1, x2) if r1 < r2 else (x2, x1))
    return sum(1 for v in rows.values()
               for (a1, b1), (a2, b2) in itertools.combinations(v, 2)
               if (a1 - a2) * (b1 - b2) < 0)


def build():
    site, n = best()
    main(write=True)  # the places file and the report
    print(f"whole tree: {n} crossings, best of 8 starts")
    # Each side of the family, arranged for itself. The couple stay in both,
    # because they are what the drawing is built around and a side with no
    # root to hang from comes out a different shape every time.
    sides = {}
    for side in ("his", "hers"):
        who = {p["id"] for p in site["people"] if p["side"] == side} | {ROOT, "angelica"}
        one, n = best(subset=who)
        sides[side] = {
            "columns": one["columns"], "rows": one["rows"],
            "at": {p["id"]: [p["x"], p["row"]] for p in one["people"]},
            "lines": one["lines"],
        }
        print(f"  {side}: {len(one['people'])} people, {n} crossings, "
              f"{one['columns']} columns, laid out on their own")
    site["views"] = sides
    with open(OUT, "w", encoding="utf-8") as f:
        json.dump(site, f, ensure_ascii=False, separators=(",", ":"))
    return 0


def ancestors(i, parents):
    found, todo = set(), list(parents(i))
    while todo:
        up = todo.pop()
        if up not in found:
            found.add(up)
            todo += parents(up)
    return found


if __name__ == "__main__":
    sys.exit(build())
