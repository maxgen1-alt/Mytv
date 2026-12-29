package com.mytv.launcher.family

/**
 * Works out where everyone goes when the whole tree is drawn at once.
 *
 * Maximilian and Angelica sit together at the middle, and the two families
 * grow away from them: his up the left, hers up the right. Whoever each
 * person is reached from first decides which side they belong to.
 *
 * A row per generation, oldest at the top. Couples sit side by side as one
 * block, children hang under their parents. The hard part is the order within
 * a row: put people in the wrong order and the lines cross the whole screen.
 * So the rows are sorted a dozen times by the average position of the family
 * above and below (the usual way of untangling a layered graph), packed tight,
 * and then each block is nudged towards its own family as far as it can go
 * without touching its neighbours.
 *
 * Positions are in columns, not pixels: one column is one person. The screen
 * decides how big a column is.
 */
class Layout(private val tree: Tree) {

    /** A person, or a couple, drawn as one block. */
    data class Unit(val members: List<String>, val row: Int) {
        val width: Float get() = 1f + SIDE_BY_SIDE * (members.size - 1)
    }

    data class Spot(val x: Float, val row: Int)

    data class Line(val from: String, val to: String, val kind: Kind) {
        enum class Kind { PARENT, COUPLE, SIBLING, RELATIVE }
    }

    private val units: List<Unit>
    private val unitOf = HashMap<String, Int>()
    private val side = HashMap<String, Int>()
    private var rootUnit = 0
    private val x = HashMap<Int, Float>()
    private val rows = sortedMapOf<Int, MutableList<Int>>(compareByDescending { it })

    /** Where each person sits. x is the left edge in columns, row 0 is the top. */
    val spots: Map<String, Spot>

    /** Every line to draw between people. */
    val lines: List<Line>

    val columns: Float
    val rowCount: Int

    init {
        // Couples become one block; everyone else stands alone.
        val made = ArrayList<Unit>()
        tree.people.forEach { person ->
            if (person.id in unitOf) return@forEach
            val partner = person.spouses.firstOrNull { it !in unitOf && tree[it] != null }
            val members = listOfNotNull(person.id, partner)
            val row = members.maxOf { tree.generation(it) }
            members.forEach { unitOf[it] = made.size }
            made += Unit(members, row)
        }
        units = made
        rootUnit = unitOf[Family.ROOT] ?: 0
        units.indices.forEach { rows.getOrPut(units[it].row) { ArrayList() } += it }

        // Walk outward from the couple at the middle, both at once. Whoever
        // reaches a person first claims them, so each relative ends up on the
        // side of the family they actually belong to.
        val mate = tree[Family.ROOT]?.spouses?.firstOrNull { tree[it] != null }
        side[Family.ROOT] = LEFT
        if (mate != null) side[mate] = RIGHT
        val queue = ArrayDeque(listOfNotNull(Family.ROOT, mate))
        while (queue.isNotEmpty()) {
            val here = queue.removeFirst()
            val person = tree[here] ?: continue
            val near = tree.parents(person) + tree.children(person) +
                tree.partners(person) + tree.siblings(person) + tree.relatives(person)
            near.forEach {
                if (it.id !in side) { side[it.id] = side.getValue(here); queue += it.id }
            }
        }
        tree.people.forEach { side.putIfAbsent(it.id, LEFT) }

        val order = rows.keys.toList()                       // oldest first
        order.forEach(::pack)

        var bestCost = cost(order)
        var best = snapshot()
        repeat(ORDERING_PASSES) { pass ->
            val downwards = pass % 2 == 0
            val useMedian = pass % 4 >= 2
            (if (downwards) order else order.asReversed()).forEach { row ->
                val line = rows.getValue(row)
                val key = line.associateWith { unit ->
                    anchor(unit, downwards, useMedian) ?: anchor(unit, !downwards, useMedian)
                        ?: middle(unit)
                }
                val by = compareBy<Int>({ key.getValue(it) }, { it })
                val left = line.filter { sideOf(it) < 0 }.sortedWith(by)
                val right = line.filter { sideOf(it) > 0 }.sortedWith(by)
                val hasRoot = rootUnit in line
                line.clear()
                line += left
                if (hasRoot) line += rootUnit
                line += right
                pack(row)
            }
            val here = cost(order)
            if (here < bestCost) { bestCost = here; best = snapshot() }
        }

        // Swapping neighbours is not enough: a sister stranded eight places
        // away needs the whole journey at once, and every single step of it
        // scores worse than staying put. So try every landing spot.
        restore(best)
        order.forEach(::pack)
        repeat(SWAP_PASSES) {
            var moved = false
            order.forEach { row ->
                val line = rows.getValue(row)
                var i = 0
                while (i < line.size) {
                    val unit = line[i]
                    if (unit != rootUnit) {
                        val before = ArrayList(line)
                        var landed = false
                        for (j in line.indices) {
                            if (j == i || line[j] == rootUnit) continue
                            if (sideOf(line[j]) != sideOf(unit)) continue
                            val trial = ArrayList(before)
                            trial.removeAt(i)
                            trial.add(j, unit)
                            line.clear(); line += trial
                            pack(row)
                            val here = cost(order)
                            if (here < bestCost - 1e-4f) {
                                bestCost = here; moved = true; landed = true
                                break
                            }
                            line.clear(); line += before
                            pack(row)
                        }
                        if (landed) { i = 0; continue }
                    }
                    i++
                }
            }
            if (!moved) return@repeat
        }
        repeat(NUDGE_PASSES) { pass ->
            (if (pass % 2 == 0) order else order.asReversed()).forEach(::nudge)
        }

        val left = x.values.minOrNull() ?: 0f
        x.keys.forEach { x[it] = x.getValue(it) - left }

        val rowIndex = order.withIndex().associate { (i, g) -> g to i }
        spots = buildMap {
            units.forEachIndexed { i, unit ->
                unit.members.forEachIndexed { k, id ->
                    put(id, Spot(x.getValue(i) + k * SIDE_BY_SIDE, rowIndex.getValue(unit.row)))
                }
            }
        }
        columns = units.indices.maxOfOrNull { x.getValue(it) + units[it].width } ?: 1f
        rowCount = order.size

        lines = buildList {
            tree.people.forEach { p ->
                listOfNotNull(p.father, p.mother).forEach { parent ->
                    if (tree[parent] != null) add(Line(parent, p.id, Line.Kind.PARENT))
                }
                units[unitOf.getValue(p.id)].members.let { m ->
                    if (m.size == 2 && m[0] == p.id) add(Line(m[0], m[1], Line.Kind.COUPLE))
                }
                p.siblingsNamed.forEach { if (it > p.id && tree[it] != null) add(Line(p.id, it, Line.Kind.SIBLING)) }
                p.relatives.forEach { if (it > p.id && tree[it] != null) add(Line(p.id, it, Line.Kind.RELATIVE)) }
            }
        }
    }

    private fun parentUnits(unit: Int) = units[unit].members
        .flatMap { id -> tree[id]?.let(tree::parents).orEmpty() }
        .mapNotNull { unitOf[it.id] }.distinct()

    private fun childUnits(unit: Int) = units[unit].members
        .flatMap { id -> tree[id]?.let(tree::children).orEmpty() }
        .mapNotNull { unitOf[it.id] }.distinct()


    private fun snapshot(): Map<Int, List<Int>> = rows.mapValues { it.value.toList() }

    private fun restore(snap: Map<Int, List<Int>>) {
        snap.forEach { (row, line) ->
            rows.getValue(row).let { it.clear(); it += line }
        }
    }

    /** How many parent lines cross each other, counted on the orderings alone. */
    private fun crossingsBetween(older: Int, younger: Int): Int {
        val above = rows.getValue(older).withIndex().associate { (i, u) -> u to i }
        val below = rows.getValue(younger)
        val edges = ArrayList<Pair<Int, Int>>()
        below.forEachIndexed { i, unit ->
            parentUnits(unit).forEach { p -> above[p]?.let { edges += it to i } }
        }
        var count = 0
        for (i in edges.indices) for (j in i + 1 until edges.size) {
            val (ai, bi) = edges[i]
            val (aj, bj) = edges[j]
            if ((ai - aj) * (bi - bj) < 0) count++
        }
        return count
    }

    /**
     * How far apart a set of brothers and sisters is spread. This is what
     * actually makes a tree look woven: two sisters at opposite ends of a row
     * drag two long lines out of the same parents and across everything between.
     */
    private fun siblingSpread(): Float {
        var out = 0f
        units.indices.forEach { unit ->
            val kids = childUnits(unit).filter { x.containsKey(it) }.map(::middle)
            if (kids.size > 1) {
                out += (kids.max() - kids.min()) - SIDE_BY_SIDE * (kids.size - 1)
            }
        }
        return out
    }

    /**
     * A tree reads badly for two reasons: lines that cross, and families torn
     * apart across the row. Score both, or fixing one wrecks the other.
     */
    /**
     * How far a child sits from its own parents.
     *
     * Sibling spread misses the single child placed six columns off its
     * parents: one child cannot be spread, but it still drags one long line
     * across the whole drawing. Only the excess over a few columns counts,
     * because short hops are what a tree is made of, and penalising every
     * edge equally was tried and made the weave worse.
     */
    private fun parentReach(): Float {
        var out = 0f
        units.indices.forEach { unit ->
            val here = x[unit] ?: return@forEach
            childUnits(unit).filter { x.containsKey(it) }.forEach { kid ->
                out += maxOf(0f, kotlin.math.abs(middle(kid) - middle(unit)) - REACH_FREE)
            }
        }
        return out
    }

    private fun cost(order: List<Int>): Float {
        var crossings = 0
        for (i in 0 until order.size - 1) crossings += crossingsBetween(order[i], order[i + 1])
        return crossings + SIBLING_WEIGHT * siblingSpread() + REACH_WEIGHT * parentReach()
    }

    /** Where a unit wants to sit: the middle, or the midpoint, of its relatives. */
    private fun anchor(unit: Int, children: Boolean, median: Boolean): Float? {
        val near = (if (children) childUnits(unit) else parentUnits(unit))
            .filter { x.containsKey(it) }.map(::middle)
        if (near.isEmpty()) return null
        if (!median) return near.average().toFloat()
        return near.sorted()[near.size / 2]
    }

    private fun middle(unit: Int) = x.getValue(unit) + units[unit].width / 2

    private fun average(unit: Int, children: Boolean): Float? {
        val near = if (children) childUnits(unit) else parentUnits(unit)
        val xs = near.filter { x.containsKey(it) }.map(::middle)
        return if (xs.isEmpty()) null else xs.average().toFloat()
    }

    /** Which family a block belongs to. The couple at the middle belongs to neither. */
    private fun sideOf(unit: Int): Int = when {
        unit == rootUnit -> 0
        units[unit].members.sumOf { side[it] ?: LEFT } > 0 -> RIGHT
        else -> LEFT
    }

    /**
     * Lays a row out from the middle: one family grows leftwards, the other
     * rightwards, and neither ever crosses the line between them.
     */
    private fun pack(row: Int) {
        val line = rows.getValue(row)
        val left = line.filter { sideOf(it) < 0 }
        val right = line.filter { sideOf(it) > 0 }
        val hasRoot = rootUnit in line
        if (hasRoot) x[rootUnit] = -units[rootUnit].width / 2
        var cursor = if (hasRoot) x.getValue(rootUnit) - GAP else -GAP / 2
        left.asReversed().forEach { unit ->          // the ones nearest the middle first
            x[unit] = cursor - units[unit].width
            cursor = x.getValue(unit) - GAP
        }
        cursor = if (hasRoot) x.getValue(rootUnit) + units[rootUnit].width + GAP else GAP / 2
        right.forEach { unit ->
            x[unit] = cursor
            cursor += units[unit].width + GAP
        }
        line.clear()
        line += left
        if (hasRoot) line += rootUnit
        line += right
    }

    /** Slides each block towards its family, as far as its neighbours allow. */
    private fun nudge(row: Int) {
        val line = rows.getValue(row)
        line.forEachIndexed { i, unit ->
            if (unit == rootUnit) return@forEachIndexed
            val parents = parentUnits(unit).filter { x.containsKey(it) }.map(::middle)
            val children = childUnits(unit).filter { x.containsKey(it) }.map(::middle)
            val family = parents + children
            if (family.isEmpty()) return@forEachIndexed
            val low = if (i > 0) line[i - 1].let { x.getValue(it) + units[it].width + GAP } else -BIG
            var high = if (i < line.size - 1) x.getValue(line[i + 1]) - GAP - units[unit].width else BIG
            var floor = low
            // Neither family may wander across the middle into the other's half.
            if (sideOf(unit) < 0) high = minOf(high, -GAP / 2 - units[unit].width)
            else floor = maxOf(floor, GAP / 2)
            if (floor > high) return@forEachIndexed
            x[unit] = (family.average().toFloat() - units[unit].width / 2).coerceIn(floor, high)
        }
    }

    private companion object {
        const val LEFT = -1
        const val RIGHT = 1
        const val SIDE_BY_SIDE = 0.95f
        const val GAP = 0.5f
        const val ORDERING_PASSES = 30
        const val SWAP_PASSES = 12
        const val SIBLING_WEIGHT = 0.8f
        const val REACH_WEIGHT = 0.8f
        const val REACH_FREE = 3f
        const val NUDGE_PASSES = 40
        const val BIG = 1e9f
    }
}
