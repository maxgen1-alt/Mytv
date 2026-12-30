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
    data class Unit(var members: List<String>, val row: Int) {
        val width: Float get() = 1f + SIDE_BY_SIDE * (members.size - 1)
    }

    data class Spot(val x: Float, val row: Int)

    data class Line(val from: String, val to: String, val kind: Kind) {
        /** FORMER is a marriage that has ended, drawn apart from one that
         *  holds. SIBLING joins a brother and sister whose parents nobody has
         *  named, which is the only case where no other line already does. */
        enum class Kind { PARENT, COUPLE, FORMER, SIBLING, RELATIVE }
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

    /**
     * Which of the family's main lines a person belongs to, and how far down it
     * they sit.
     *
     * The first step out of the root couple names the line: everyone reached
     * through Valentina is a Krivosheyev, everyone through Zhanna a Rusovskiy.
     * Within a line, the step count is how many hops of blood or marriage
     * separate someone from Maximilian and Angelica.
     *
     * Counting crossings cannot see any of this, which is how a cousin seven
     * steps away ends up at Maximilian's elbow while a first cousin sits at
     * the far end of the same line.
     */
    private val walk: Pair<Map<String, String?>, Map<String, Int>> by lazy {
        val whose = HashMap<String, String?>()
        val steps = HashMap<String, Int>()
        var frontier = units[rootUnit].members.toList()
        frontier.forEach { steps[it] = 0 }
        var step = 0
        while (frontier.isNotEmpty()) {
            step++
            val next = ArrayList<String>()
            frontier.forEach { id ->
                val p = tree[id] ?: return@forEach
                // A cousin branch that leaves the trunk far from the couple
                // starts a line of its own: going up to an ancestor and then
                // sideways to their brother or sister is how such a branch
                // departs. Only when it departs deep, though. Cutting at every
                // sibling step shatters the near family into tiny lines and
                // the drawing falls apart; cutting nowhere left the Vekslers
                // on Maximilian's father's line, ranked as close to the middle
                // as he is, standing at his elbow in the couple's own row.
                val reach = (tree.parents(p) + tree.children(p) + tree.partners(p))
                    .map { it to false } + tree.siblings(p).map { it to true }
                reach.forEach { (q, sideways) ->
                    if (q.id !in steps) {
                        steps[q.id] = step
                        // Never cut the line at a brother or sister whose
                        // own parents nobody has named. That sideways step is
                        // their only tie to the rest of the family, and a
                        // branch is laid outside the whole of the line it
                        // leaves, so cutting there is what put Tsilya's
                        // family a dozen columns from her brother Grigory
                        // with another family standing in between.
                        val rooted = listOfNotNull(q.father, q.mother)
                            .any { tree[it] != null }
                        whose[q.id] =
                            if (step == 1 || (sideways && step >= SPLIT_DEPTH && rooted)) q.id
                            else whose[id]
                        next += q.id
                    }
                }
            }
            frontier = next
        }
        whose to steps
    }

    /** A unit takes the line and depth of whichever member is closest, so a
     *  spouse married in is placed by the relative they came with. */
    private val unitLine: Map<Int, String?> by lazy {
        units.indices.associateWith { u ->
            walk.first[units[u].members.minByOrNull { walk.second[it] ?: FAR } ?: ""]
        }
    }
    private val unitSteps: Map<Int, Int> by lazy {
        units.indices.associateWith { u ->
            units[u].members.mapNotNull { walk.second[it] }.minOrNull() ?: FAR
        }
    }

    /** 0 where Maximilian has said he is close to someone in this unit. Used
     *  only to settle ties between relatives the same distance away. */
    private val unitNear: Map<Int, Int> by lazy {
        units.indices.associateWith { u ->
            if (units[u].members.any { tree[it]?.near == true }) 0 else 1
        }
    }

    /* Grouping on the family a person is coloured by, instead of on this
     * walk, was built and measured and deliberately not kept. It works on its
     * own terms: colour switches fall from 46 to 31, against a floor of 28,
     * most rows come out as single blocks, long lines halve from 30 to 15 and
     * Tsilya closes to 2.45 columns. The reason it is not here is that a
     * married couple can only stand in one family's block, so the other
     * partner is pulled away from their own people: Rita ends up eight people
     * from her sister Zoya, and in a near variant Alla's father ended up 23
     * columns from her. Asked to choose, Maximilian kept sisters together.
     * It also cost 12 crossings and took the worst sweep from 11.9 to 14.3.
     *
     * What remains is not a bug to chase. Every stray colour in the drawing
     * is a married-in spouse standing beside their partner, Maximilian's own
     * parents among them, and two families meeting at a marriage is what a
     * family tree is.
     */
    /** Lines ranked by how close they come to the couple: nearest against the
     *  middle, most distant out at the edge. Ties break on the name so the
     *  drawing is the same from one build to the next. */
    private val lineRank: Map<String?, Int> by lazy {
        val out = HashMap<String?, Int>()
        unitLine.values.filterNotNull().distinct()
            .sortedWith(compareBy(
                { ln -> units.indices.filter { unitLine[it] == ln }
                    .minOf { unitSteps.getValue(it) } },
                { it }))
            .forEachIndexed { i, ln -> out[ln] = i + 1 }
        out[null] = 0
        out
    }

    private fun lineOrder(u: Int) = lineRank.getValue(unitLine[u])

    /** Which family line a person belongs to, for tests and for callers that
     *  want to colour or group by it. */
    fun lineOfPerson(id: String): String? = unitOf[id]?.let { unitLine[it] }

    /** How many steps of blood or marriage separate a person from the couple. */
    fun stepsOfPerson(id: String): Int = walk.second[id] ?: FAR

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

        // Seed every row with the lines in order and, inside each line, the
        // closest relatives first. This matters more than it looks: the passes
        // below only improve locally and are never allowed to move anyone out
        // of their own line, so this is the structure they work within rather
        // than something they can quietly undo.
        rows.values.forEach { line ->
            fun seed(flip: Int) = compareBy<Int>(
                { flip * lineOrder(it) }, { flip * unitSteps.getValue(it) },
                { flip * unitNear.getValue(it) }, { it })
            val seeded = line.filter { sideOf(it) < 0 }.sortedWith(seed(-1)) +
                line.filter { sideOf(it) == 0 } +
                line.filter { sideOf(it) > 0 }.sortedWith(seed(1))
            line.clear()
            line += seeded
        }
        order.forEach { pack(it) }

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
                // The line comes first and the key only orders within it.
                // Sorting whole rows by where the parents sit reads well row
                // by row and yet shuffles the lines into a different order in
                // every row, so a reader following one family down the page
                // keeps losing it.
                // Line and depth are mirrored on the left, because pack()
                // lays that half out from the middle outwards: its last unit
                // is the one touching the couple. Sorting both halves the
                // same way put the closest relatives furthest out on the
                // left, which is how Maximilian's own parents ended up
                // sixteen columns from him. The parents' position does not
                // flip; it is a real coordinate, and larger means righter.
                fun by(flip: Int) = compareBy<Int>(
                    { flip * lineOrder(it) }, { flip * unitSteps.getValue(it) },
                    { flip * unitNear.getValue(it) }, { key.getValue(it) }, { it })
                val left = line.filter { sideOf(it) < 0 }.sortedWith(by(-1))
                val right = line.filter { sideOf(it) > 0 }.sortedWith(by(1))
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
                            // Only inside its own family line: letting a unit
                            // land anywhere is what lets lines interleave, and
                            // an interleaved tree cannot be followed however
                            // few lines it crosses.
                            if (unitLine[line[j]] != unitLine[unit]) continue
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

        // Move a whole family line as a block. A unit may only be relocated
        // within its own line, so a line holding a single unit in some row
        // could never move at all, whatever the cost said: that is why the
        // Vekslers sat at the couple's elbow and no weight would shift them.
        // Sliding an entire run to another run's boundary cannot split any
        // line, so contiguity survives by construction, and the cost decides
        // whether it is worth doing rather than a rule imposing it.
        repeat(RUN_PASSES) {
            var moved = false
            order.forEach { row ->
                val line = rows.getValue(row)
                var blocks = runsOf(line)
                var b = 0
                while (b < blocks.size) {
                    val run = blocks[b]
                    if (run.size == 1 && run[0] == rootUnit || unitLine[run[0]] == null) {
                        b++; continue
                    }
                    val rest = blocks.filterIndexed { k, _ -> k != b }
                    var landed = false
                    for (at in 0..rest.size) {
                        val trial = (rest.take(at) + listOf(run) + rest.drop(at)).flatten()
                        // Never across the couple, who hold the middle.
                        if (trial.map(::sideOf) != trial.map(::sideOf).sorted()) continue
                        val before = ArrayList(line)
                        line.clear(); line += trial
                        pack(row)
                        if (cost(order) < bestCost - 1e-4f) {
                            bestCost = cost(order); moved = true; landed = true
                            blocks = runsOf(rows.getValue(row))
                            break
                        }
                        line.clear(); line += before
                        pack(row)
                    }
                    if (!landed) b++
                }
            }
            if (!moved) return@repeat
        }

        // A unit standing at the end of its line's stretch may step across to
        // another stretch's edge. Isaak is the only Gendler among the
        // Sharkanskys, on the same line and the same distance out, and the
        // passes had slid the Skralivetskys in between him and his daughter.
        // He could not get past them: a unit was only ever allowed to move
        // within its own stretch. Taking one off the end splits nothing, and
        // landing on an edge splits nothing, so the families stay whole.
        repeat(RUN_PASSES) {
            var moved = false
            order.forEach { row ->
                val line = rows.getValue(row)
                // Recomputed after every move. Taking one unit out changes
                // which units are now at the ends, and working from a list
                // made before the move let a unit leave the middle of its
                // stretch and cut it in two.
                val tried = HashSet<Int>()
                while (true) {
                    val unit = runsOf(line).filter {
                        !(it.size == 1 && it[0] == rootUnit) && unitLine[it[0]] != null
                    }.flatMap {
                        if (it.size == 1) listOf(it[0]) else listOf(it.first(), it.last())
                    }.firstOrNull { it !in tried } ?: break
                    tried += unit
                    val before = ArrayList(line)
                    val rest = before.filter { it != unit }
                    val stops = listOf(0) + (1 until rest.size).filter {
                        unitLine[rest[it]] != unitLine[rest[it - 1]]
                    } + listOf(rest.size)
                    for (at in stops) {
                        val trial = rest.take(at) + listOf(unit) + rest.drop(at)
                        if (trial == before) continue
                        if (trial.map(::sideOf) != trial.map(::sideOf).sorted()) continue
                        line.clear(); line += trial
                        pack(row)
                        if (cost(order) < bestCost - 1e-4f) {
                            bestCost = cost(order); moved = true
                            break
                        }
                        line.clear(); line += before
                        pack(row)
                    }
                }
            }
            if (!moved) return@repeat
        }

        // Turn a pair round where it helps. A husband and wife stand side by
        // side and which of them is on which side is a free choice, so it
        // should go to whichever of them has more to reach on that side.
        repeat(RUN_PASSES) {
            var moved = false
            units.indices.forEach { u ->
                if (units[u].members.size >= 2 && x[u] != null) {
                    val row = units[u].row
                    units[u].members = units[u].members.reversed()
                    pack(row)
                    if (cost(order) < bestCost - 1e-4f) {
                        bestCost = cost(order); moved = true
                    } else {
                        units[u].members = units[u].members.reversed()
                        pack(row)
                    }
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
                // Every marriage gets a line, not only the one whose spouse
                // happens to share the drawing unit. A person married twice
                // has just one partner standing beside them, and the other
                // was left with no line to anyone at all. The web build has
                // always drawn all of them; this is the Kotlin side catching
                // up, found when Rita's second husband appeared unattached.
                p.spouses.forEach {
                    if (it > p.id && tree[it] != null) {
                        // Whoever is listed first is the spouse of today, so a
                        // marriage either side has further down its list is one
                        // that ended.
                        val over = p.spouses.indexOf(it) > 0 ||
                            (tree[it]?.spouses?.indexOf(p.id) ?: 0) > 0
                        add(Line(p.id, it, if (over) Line.Kind.FORMER else Line.Kind.COUPLE))
                    }
                }
                // Where the parents are known their own lines already join
                // the children, so a sibling line is drawn only when they are
                // not: that is how Tsilya's whole family sat off to one side
                // joined to nothing, her brother Grigory being the only link
                // to the rest of the tree and it never drawn.
                p.siblingsNamed.forEach {
                    val q = tree[it]
                    val shared = q != null &&
                        (listOfNotNull(p.father, p.mother) intersect
                            listOfNotNull(q.father, q.mother).toSet()).isNotEmpty()
                    if (it > p.id && q != null && !shared) add(Line(p.id, it, Line.Kind.SIBLING))
                }
                p.relatives.forEach { if (it > p.id && tree[it] != null) add(Line(p.id, it, Line.Kind.RELATIVE)) }
            }
            // Brothers and sisters who do share parents were left to the two
            // parent lines meeting overhead, which is not what anyone looks
            // at: Kirill and Liza are brother and sister with nothing drawn
            // between them. They are joined along the row in the order they
            // stand, so four of them make three links rather than six.
            val drawn = map { it.from to it.to }.toMutableSet()
            tree.people.forEach { mum ->
                val kids = tree.people
                    .filter { it.father == mum.id || it.mother == mum.id }
                    .filter { spots[it.id] != null }
                    .sortedBy { spots.getValue(it.id).x }
                kids.zipWithNext { a, b ->
                    val pair = if (a.id < b.id) a.id to b.id else b.id to a.id
                    if (pair !in drawn &&
                        spots.getValue(a.id).row == spots.getValue(b.id).row
                    ) {
                        drawn += pair
                        add(Line(pair.first, pair.second, Line.Kind.SIBLING))
                    }
                }
            }
        }
    }

    private fun parentUnits(unit: Int) = units[unit].members
        .flatMap { id -> tree[id]?.let(tree::parents).orEmpty() }
        .mapNotNull { unitOf[it.id] }.distinct()

    private fun childUnits(unit: Int) = units[unit].members
        .flatMap { id -> tree[id]?.let(tree::children).orEmpty() }
        .mapNotNull { unitOf[it.id] }.distinct()


    /** A row cut into unbroken stretches of one family line per side. */
    private fun runsOf(line: List<Int>): List<List<Int>> {
        val out = ArrayList<List<Int>>()
        var i = 0
        while (i < line.size) {
            var j = i
            while (j + 1 < line.size && line[j + 1] != rootUnit && line[i] != rootUnit &&
                unitLine[line[j + 1]] == unitLine[line[i]] &&
                sideOf(line[j + 1]) == sideOf(line[i])
            ) j++
            out += line.subList(i, j + 1).toList()
            i = j + 1
        }
        return out
    }

    private fun snapshot(): Map<Int, List<Int>> = rows.mapValues { it.value.toList() }

    private fun restore(snap: Map<Int, List<Int>>) {
        snap.forEach { (row, line) ->
            rows.getValue(row).let { it.clear(); it += line }
        }
    }

    /** How many parent lines cross each other, counted on the orderings alone. */
    /**
     * Where one person stands, not the middle of the pair they are in.
     * Counting crossings between whole units meant a couple could be turned
     * round with no effect on the score at all, because both partners
     * reported the same position, so turning one round was not a move the
     * search could even weigh.
     */
    private fun seat(id: String): Float {
        val u = unitOf[id] ?: return 0f
        return (x[u] ?: 0f) + units[u].members.indexOf(id) * SIDE_BY_SIDE
    }

    private fun crossingsBetween(older: Int, younger: Int): Int {
        val above = rows.getValue(older).toHashSet()
        val edges = ArrayList<Pair<Float, Float>>()
        rows.getValue(younger).forEach { unit ->
            units[unit].members.forEach { child ->
                listOfNotNull(tree[child]?.father, tree[child]?.mother).forEach { p ->
                    val pu = unitOf[p]
                    if (pu != null && pu in above && x[pu] != null && x[unit] != null) {
                        edges += seat(p) to seat(child)
                    }
                }
            }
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

    /**
     * How wrongly each family line is ordered along itself.
     *
     * Only units of the same line are ever compared, which is what makes this
     * cheap to satisfy: comparing everyone with everyone pits closeness against
     * the crossing count for every column and loses, while asking only that one
     * line runs in order from the middle outwards is nearly free, because the
     * crossing count mostly does not care which way round a line's own members
     * sit. Each pair counts by how big the mistake is, so a cousin seven steps
     * out standing inside a first cousin weighs more than two distant ones in
     * the wrong order.
     */
    private fun lineDisorder(): Float {
        val here = x[rootUnit]?.let { middle(rootUnit) } ?: return 0f
        var bad = 0
        rows.values.forEach { line ->
            line.filter { it != rootUnit && x.containsKey(it) && unitLine[it] != null }
                .groupBy { unitLine[it] }
                .values.forEach { members ->
                    val pts = members
                        .map { Math.abs(middle(it) - here) to unitSteps.getValue(it) }
                        .sortedBy { it.first }
                    for (a in pts.indices) for (b in a + 1 until pts.size) {
                        if (pts[a].second > pts[b].second) bad += pts[a].second - pts[b].second
                    }
                }
        }
        return bad.toFloat()
    }

    private fun cost(order: List<Int>): Float {
        var crossings = 0
        for (i in 0 until order.size - 1) crossings += crossingsBetween(order[i], order[i + 1])
        return crossings + SIBLING_WEIGHT * siblingSpread() +
            REACH_WEIGHT * parentReach() + LINE_WEIGHT * lineDisorder()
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
        const val LINE_WEIGHT = 1.0f

        /** How deep a cousin branch must leave the trunk to become its own
         *  line. Cutting at every sibling step shatters the near family. */
        const val SPLIT_DEPTH = 4
        const val RUN_PASSES = 8

        /** Nobody is this many steps away; it marks "no path at all". */
        const val FAR = 99
        const val SIBLING_WEIGHT = 0.8f
        const val REACH_WEIGHT = 0.4f
        const val REACH_FREE = 3f
        const val NUDGE_PASSES = 40
        const val BIG = 1e9f
    }
}
