package com.mytv.launcher.family

/**
 * Works out where everyone goes when the whole tree is drawn at once.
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
        units.indices.forEach { rows.getOrPut(units[it].row) { ArrayList() } += it }

        val order = rows.keys.toList()                       // oldest first
        order.forEach(::pack)
        repeat(ORDERING_PASSES) { pass ->
            val downwards = pass % 2 == 0
            (if (downwards) order else order.asReversed()).forEach { row ->
                val key = rows.getValue(row).associateWith { unit ->
                    average(unit, downwards) ?: average(unit, !downwards) ?: middle(unit)
                }
                rows.getValue(row).sortWith(compareBy({ key.getValue(it) }, { it }))
                pack(row)
            }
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

    private fun middle(unit: Int) = x.getValue(unit) + units[unit].width / 2

    private fun average(unit: Int, children: Boolean): Float? {
        val near = if (children) childUnits(unit) else parentUnits(unit)
        val xs = near.filter { x.containsKey(it) }.map(::middle)
        return if (xs.isEmpty()) null else xs.average().toFloat()
    }

    /** Lays a row out left to right with a fixed gap, keeping the order it is in. */
    private fun pack(row: Int) {
        var cursor = 0f
        rows.getValue(row).forEach { unit ->
            x[unit] = cursor
            cursor += units[unit].width + GAP
        }
    }

    /** Slides each block towards its family, as far as its neighbours allow. */
    private fun nudge(row: Int) {
        val line = rows.getValue(row)
        line.forEachIndexed { i, unit ->
            val parents = parentUnits(unit).filter { x.containsKey(it) }.map(::middle)
            val children = childUnits(unit).filter { x.containsKey(it) }.map(::middle)
            val family = parents + children
            if (family.isEmpty()) return@forEachIndexed
            val low = if (i > 0) line[i - 1].let { x.getValue(it) + units[it].width + GAP } else -BIG
            val high = if (i < line.size - 1) x.getValue(line[i + 1]) - GAP - units[unit].width else BIG
            if (low > high) return@forEachIndexed
            x[unit] = (family.average().toFloat() - units[unit].width / 2).coerceIn(low, high)
        }
    }

    private companion object {
        const val SIDE_BY_SIDE = 0.95f
        const val GAP = 0.5f
        const val ORDERING_PASSES = 12
        const val NUDGE_PASSES = 40
        const val BIG = 1e9f
    }
}
