package com.mytv.launcher.family

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The tree is data now, not code, so these run over the real family.json that
 * ships in the app and that the TVs download. A typo in a parent's id, a
 * marriage recorded on one side only, or a living person given a birth date
 * all fail here rather than on the TV.
 */
class FamilyTest {

    private val file = listOf("src/main/assets/family.json", "app/src/main/assets/family.json")
        .map(::File).first { it.exists() }

    private val tree: Tree = Family.parse(file.readText())!!.first
    private val people get() = tree.people

    @Test fun theFileParses() {
        assertNotNull(Family.parse(file.readText()))
        assertTrue(people.size > 70)
    }

    @Test fun rubbishIsRefusedRatherThanShown() {
        assertEquals(null, Family.parse("not json at all"))
        assertEquals(null, Family.parse("""{"people": []}"""))
        // A tree without the person it is drawn around is not a tree.
        assertEquals(null, Family.parse("""{"people": [{"id": "x", "name": "X"}]}"""))
    }

    @Test fun everyIdIsUnique() {
        val ids = people.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun everyLinkPointsAtSomebody() {
        val ids = people.map { it.id }.toSet()
        people.forEach { p ->
            listOfNotNull(p.father, p.mother).forEach { assertTrue("${p.id} -> $it", it in ids) }
            p.spouses.forEach { assertTrue("${p.id} ~ $it", it in ids) }
        }
    }

    /** A marriage is recorded on both sides, so either partner can be the one on screen. */
    @Test fun marriagesAgree() {
        people.forEach { p ->
            p.spouses.forEach { other ->
                assertTrue("$other does not list ${p.id}", tree[other]!!.spouses.contains(p.id))
            }
        }
    }

    @Test fun sidewaysLinksAgree() {
        people.forEach { p ->
            p.siblingsNamed.forEach { assertTrue(it, tree[it]!!.siblingsNamed.contains(p.id)) }
            p.relatives.forEach { assertTrue(it, tree[it]!!.relatives.contains(p.id)) }
        }
    }

    @Test fun everybodyCanBeReachedFromMaximilian() {
        val seen = mutableSetOf(Family.ROOT)
        var edge = listOf(tree[Family.ROOT]!!)
        while (edge.isNotEmpty()) {
            edge = edge.flatMap {
                tree.parents(it) + tree.children(it) + tree.partners(it) + tree.siblings(it) + tree.relatives(it)
            }.filter { seen.add(it.id) }
        }
        assertEquals(people.map { it.id }.toSet() - seen, emptySet<String>())
    }

    @Test fun nobodyIsTheirOwnAncestor() {
        people.forEach { p ->
            val seen = mutableSetOf(p.id)
            var level = tree.parents(p)
            var depth = 0
            while (level.isNotEmpty() && depth++ < 20) {
                assertTrue("loop at ${p.id}", level.none { it.id in seen })
                seen += level.map { it.id }
                level = level.flatMap(tree::parents)
            }
        }
    }

    @Test fun theTreeStartsAtMaximilian() {
        assertEquals(0, tree.generation(Family.ROOT))
        assertEquals(1, tree.generation("vyacheslav"))
        assertEquals(2, tree.generation("eric"))
        assertEquals(3, tree.generation("abram"))
        assertEquals(4, tree.generation("isaak-g"))
    }

    /** Living people carry names and relationships, never dates. */
    @Test fun livingPeopleHaveNoDates() {
        people.filter { it.living && it.id != Family.ROOT }.forEach {
            assertEquals("${it.id} has years", "", it.years)
        }
    }

    /** Only the photographs that ship in the app may be named, and only for the dead. */
    @Test fun thePhotographsLineUp() {
        people.mapNotNull { it.photo }.forEach {
            assertTrue("no drawable for $it", it in Family.photosByName)
        }
        // A living person gets a face only where Max named that photograph.
        people.filter { it.photo != null && it.living }
            .forEach { assertTrue("${it.id} is living and unapproved", it.photoShared) }
        assertEquals(34, people.count { it.photo != null })
    }

    @Test fun everyBranchNameIsOneWeKnow() {
        people.forEach { assertTrue(it.name, it.branch != Branch.OTHER) }
    }

    /** A birth year hidden in a sentence is still a birth year. */
    @Test fun noBirthYearsForTheLiving() {
        val birthYear = Regex("""born (in )?(1[89]\d\d|20[0-2]\d)""", RegexOption.IGNORE_CASE)
        people.filter { it.living }.forEach { p ->
            p.facts.forEach { f ->
                assertFalse("${p.id} publishes a birth year: $f", birthYear.containsMatchIn(f))
            }
        }
    }
}
