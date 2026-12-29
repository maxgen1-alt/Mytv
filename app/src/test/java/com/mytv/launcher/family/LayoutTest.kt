package com.mytv.launcher.family

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The drawing of the whole tree: everyone placed, nobody sitting on anyone. */
class LayoutTest {

    private val tree = Family.parse(
        listOf("src/main/assets/family.json", "app/src/main/assets/family.json")
            .map(::File).first { it.exists() }.readText(),
    )!!.first

    private val layout = Layout(tree)

    @Test fun everybodyGetsASpot() {
        tree.people.forEach { assertTrue(it.id, layout.spots.containsKey(it.id)) }
    }

    @Test fun nobodyOverlapsAnybody() {
        layout.spots.entries.groupBy { it.value.row }.forEach { (row, people) ->
            val sorted = people.sortedBy { it.value.x }
            sorted.zipWithNext { a, b ->
                assertTrue(
                    "row $row: ${a.key} at ${a.value.x} and ${b.key} at ${b.value.x}",
                    b.value.x - a.value.x > 0.9f,
                )
            }
        }
    }

    @Test fun aCoupleSitsSideBySide() {
        val eric = layout.spots.getValue("eric")
        val rita = layout.spots.getValue("rita")
        assertEquals(eric.row, rita.row)
        assertTrue(kotlin.math.abs(eric.x - rita.x) < 1.1f)
    }

    @Test fun olderGenerationsAreHigherUp() {
        val row = { id: String -> layout.spots.getValue(id).row }
        assertTrue(row("itsko") < row("iosif"))
        assertTrue(row("iosif") < row("fanya"))
        assertTrue(row("fanya") < row("rita"))
        assertTrue(row("rita") < row("vyacheslav"))
        assertTrue(row("vyacheslav") < row("me"))
    }

    /** Loose enough to allow a wider family, tight enough to catch a layout that unravels. */
    @Test fun itStaysOnTheScreen() {
        assertEquals(7, layout.rowCount)
        assertTrue("too wide: ${layout.columns}", layout.columns < tree.people.size * 0.75f)
    }

    @Test fun everyLineJoinsTwoPeopleWeHave() {
        layout.lines.forEach {
            assertTrue(it.from, layout.spots.containsKey(it.from))
            assertTrue(it.to, layout.spots.containsKey(it.to))
        }
        assertTrue(layout.lines.any { it.kind == Layout.Line.Kind.COUPLE })
        assertTrue(layout.lines.any { it.kind == Layout.Line.Kind.PARENT })
        assertTrue(layout.lines.any { it.kind == Layout.Line.Kind.SIBLING })
        // A dashed relative line is a placeholder for a link we cannot yet
        // draw properly. The only one became a real parent chain, so demand
        // the line only while the data still asks for one.
        if (tree.people.any { it.relatives.isNotEmpty() }) {
            assertTrue(layout.lines.any { it.kind == Layout.Line.Kind.RELATIVE })
        }
    }

    /** Nobody is left floating with no line at all: they would look like a mistake. */
    @Test fun everybodyIsJoinedToSomebody() {
        val joined = layout.lines.flatMap { listOf(it.from, it.to) }.toSet()
        assertEquals(tree.people.map { it.id }.toSet() - joined, emptySet<String>())
    }

    /**
     * Maximilian and Angelica are the middle of the picture: his family grows
     * away to one side of them, hers to the other, and neither crosses over.
     */
    @Test fun theTwoFamiliesSitOnOppositeSides() {
        val me = layout.spots.getValue("me").x
        val her = layout.spots.getValue("angelica").x
        val his = listOf("vyacheslav", "eric", "rita", "aleksandr", "alla")
        val hers = listOf("zhanna-r", "ilya-r", "yelena-rus", "rusovskiy", "yakov-rus")
        his.forEach { assertTrue(it, layout.spots.getValue(it).x < her) }
        hers.forEach { assertTrue(it, layout.spots.getValue(it).x > me) }
    }

    /** The couple really are side by side at the middle, not merely near it. */
    @Test fun theCoupleIsTheMiddleOfThePicture() {
        val me = layout.spots.getValue("me").x
        val her = layout.spots.getValue("angelica").x
        assertEquals(0.95f, her - me, 0.001f)
        val left = layout.spots.values.count { it.x < me }
        val right = layout.spots.values.count { it.x > her }
        assertTrue("left $left right $right", left > 10 && right > 10)
    }

    /**
     * The tree used to weave: a hundred crossings, and lines sweeping twenty
     * columns across the picture. These numbers are the floor, so that a
     * change to the layout cannot quietly put the weaving back.
     */
    @Test fun theLinesDoNotWeave() {
        val rows = layout.spots.values.groupBy { it.row }
        var crossings = 0
        val sorted = rows.keys.sorted()
        for (r in 0 until sorted.size - 1) {
            val edges = layout.lines
                .filter { it.kind == Layout.Line.Kind.PARENT }
                .mapNotNull { l ->
                    val a = layout.spots[l.from] ?: return@mapNotNull null
                    val b = layout.spots[l.to] ?: return@mapNotNull null
                    if (a.row == sorted[r] && b.row == sorted[r + 1]) a.x to b.x else null
                }
            for (i in edges.indices) for (j in i + 1 until edges.size) {
                if ((edges[i].first - edges[j].first) * (edges[i].second - edges[j].second) < 0) crossings++
            }
        }
        // The tree keeps growing, so a fixed count would fail on every new
        // relative rather than on a real regression. Judge the weave per edge.
        //
        // The two bars below pull against each other: squeezing children
        // closer to their parents buys shorter lines at the price of more
        // crossings. A line sweeping sixteen columns cannot be followed at
        // all, while two lines crossing near each other read fine, so the
        // long-line bar is the tight one and this is the loose one.
        val edges = layout.lines.count { it.kind == Layout.Line.Kind.PARENT }
        assertTrue("$crossings crossings over $edges edges",
            crossings <= edges * 0.7f)

        val spans = layout.lines.filter { it.kind == Layout.Line.Kind.PARENT }.mapNotNull { l ->
            val a = layout.spots[l.from]; val b = layout.spots[l.to]
            if (a != null && b != null) kotlin.math.abs(a.x - b.x) else null
        }
        assertTrue("longest sweep ${spans.max()}", spans.max() < 15f)
        assertTrue("${spans.count { it > 5f }} long lines over $edges edges",
            spans.count { it > 5f } <= edges * 0.10f)
    }

    /** Brothers and sisters belong next to each other, not at opposite ends. */
    @Test fun sistersStandTogether() {
        val rita = layout.spots.getValue("rita").x
        val zoya = layout.spots.getValue("zoya").x
        assertTrue("rita $rita zoya $zoya", kotlin.math.abs(rita - zoya) < 3f)
    }
}
