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
        assertTrue(layout.lines.any { it.kind == Layout.Line.Kind.RELATIVE })
    }

    /** Nobody is left floating with no line at all: they would look like a mistake. */
    @Test fun everybodyIsJoinedToSomebody() {
        val joined = layout.lines.flatMap { listOf(it.from, it.to) }.toSet()
        assertEquals(tree.people.map { it.id }.toSet() - joined, emptySet<String>())
    }
}
