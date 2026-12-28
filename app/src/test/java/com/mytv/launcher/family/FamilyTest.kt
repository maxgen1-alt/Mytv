package com.mytv.launcher.family

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FamilyTest {

    @Test fun everyIdIsUnique() {
        val ids = Family.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun everyLinkPointsAtSomebody() {
        val ids = Family.all.map { it.id }.toSet()
        Family.all.forEach { p ->
            listOfNotNull(p.father, p.mother).forEach { assertTrue("${p.id} -> $it", it in ids) }
            p.spouses.forEach { assertTrue("${p.id} ~ $it", it in ids) }
        }
    }

    /** A marriage is recorded on both sides, so either partner can be the one on screen. */
    @Test fun marriagesAgree() {
        Family.all.forEach { p ->
            p.spouses.forEach { other ->
                assertTrue("$other does not list ${p.id}", Family[other]!!.spouses.contains(p.id))
            }
        }
    }

    /** Named brothers, sisters and relatives point both ways too. */
    @Test fun sidewaysLinksAgree() {
        Family.all.forEach { p ->
            p.siblingsNamed.forEach { assertTrue("$it", Family[it]!!.siblingsNamed.contains(p.id)) }
            p.relatives.forEach { assertTrue("$it", Family[it]!!.relatives.contains(p.id)) }
        }
    }

    @Test fun everybodyCanBeReachedFromMaximilian() {
        val seen = mutableSetOf(Family.ROOT)
        var edge = listOf(Family[Family.ROOT]!!)
        while (edge.isNotEmpty()) {
            edge = edge.flatMap {
                Family.parents(it) + Family.children(it) + Family.partners(it) +
                    Family.siblings(it) + Family.relatives(it)
            }.filter { seen.add(it.id) }
        }
        assertEquals(Family.all.map { it.id }.toSet() - seen, emptySet<String>())
    }

    @Test fun nobodyIsTheirOwnAncestor() {
        Family.all.forEach { p ->
            val seen = mutableSetOf(p.id)
            var level = Family.parents(p)
            var depth = 0
            while (level.isNotEmpty() && depth++ < 20) {
                assertTrue("loop at ${p.id}", level.none { it.id in seen })
                seen += level.map { it.id }
                level = level.flatMap(Family::parents)
            }
        }
    }

    @Test fun theTreeStartsAtMaximilian() {
        assertEquals(0, Family.generation(Family.ROOT))
        assertEquals(1, Family.generation("vyacheslav"))
        assertEquals(2, Family.generation("eric"))
        assertEquals(3, Family.generation("abram"))
        assertEquals(4, Family.generation("isaak-g"))
    }

    /** Living people carry names and relationships, never dates. */
    @Test fun livingPeopleHaveNoDates() {
        Family.all.filter { it.living && it.id != Family.ROOT }.forEach {
            assertEquals("${it.id} has years", "", it.years)
        }
    }

    @Test fun everyPhotographBelongsToSomebodyWhoHasDied() {
        Family.all.filter { it.photo != null }.forEach { assertTrue(it.id, !it.living) }
        assertEquals(13, Family.all.count { it.photo != null })
    }
}
