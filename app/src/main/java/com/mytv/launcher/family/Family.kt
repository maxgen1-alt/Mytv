package com.mytv.launcher.family

import androidx.annotation.DrawableRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mytv.launcher.R
import org.json.JSONArray
import org.json.JSONObject

/**
 * The family tree behind the Family row on the home screen.
 *
 * The tree itself is not in this file: it is `assets/family.json`, and the TVs
 * fetch a fresh copy of that file from the repository every time the screen
 * opens. So adding a name is editing one JSON file, with no new version of the
 * app and nothing to install. The copy inside the app is the fallback, used
 * until the first fetch lands and whenever the TV is offline.
 *
 * Everything in it was either told to us by the family or read in a record.
 * Where a name is only a family memory it says so, and where a person is only
 * known from a patronymic it says that too. Living people are names and
 * relationships only.
 */
enum class Branch(val label: String, val color: Long, val glow: Long) {
    GENDLER("Gendler", 0xFFF0B429, 0xFFFFE08A),
    MORDKOVICH("Mordkovich", 0xFF5FD38A, 0xFFAEF5C8),
    KRIVOSHEYEV("Krivosheyev", 0xFF4FA8F5, 0xFF9FD6FF),
    VINOGRADOV("Vinogradov", 0xFFFF7A8A, 0xFFFFB9C2),
    ROZENFELD("Rozenfeld", 0xFFB06BF5, 0xFFD9B4FF),
    ALEKSEYEV("Alekseyev", 0xFF2FD4C8, 0xFF9BF2EC),
    OTHER("Family", 0xFFC8CBD6, 0xFFEDEFF5);

    companion object {
        fun of(name: String?) = entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: OTHER
    }
}

data class Person(
    val id: String,
    val name: String,
    val branch: Branch,
    val living: Boolean = false,
    val father: String? = null,
    val mother: String? = null,
    val spouses: List<String> = emptyList(),
    /** Brothers and sisters we know of without knowing the parents they share. */
    val siblingsNamed: List<String> = emptyList(),
    /** In the family for certain, but the exact link has not been worked out. */
    val relatives: List<String> = emptyList(),
    /** "1936 - 2015", "b. 1902", or empty when we do not know. */
    val years: String = "",
    val place: String = "",
    /** Short lines shown on the person's card. */
    val facts: List<String> = emptyList(),
    /** A photograph that ships inside the app, named without the fam_ prefix. */
    val photo: String? = null,
    /** Set only where Max named this living person's photograph himself. */
    val photoShared: Boolean = false,
    /** Maximilian's own word that he is close to this person. Two first
     *  cousins are the same distance away and the drawing cannot prefer one;
     *  this settles that tie and nothing else. */
    val near: Boolean = false,
    /** A photograph added later, loaded over the network. */
    val photoUrl: String? = null,
) {
    @get:DrawableRes val photoRes: Int? get() = photo?.let(Family.photosByName::get)
    val hasPicture: Boolean get() = photoRes != null || !photoUrl.isNullOrBlank()
}

/** Everyone, and the ways they are joined up. */
class Tree(val people: List<Person>) {
    private val byId = people.associateBy { it.id }

    operator fun get(id: String): Person? = byId[id]

    fun parents(p: Person): List<Person> = listOfNotNull(p.father, p.mother).mapNotNull(byId::get)

    fun children(p: Person): List<Person> = people.filter { it.father == p.id || it.mother == p.id }

    fun partners(p: Person): List<Person> = p.spouses.mapNotNull(byId::get)

    /** In the family, but the exact link is still open. */
    fun relatives(p: Person): List<Person> = p.relatives.mapNotNull(byId::get)

    fun siblings(p: Person): List<Person> {
        val named = p.siblingsNamed.mapNotNull(byId::get)
        if (p.father == null && p.mother == null) return named
        val shared = people.filter {
            it.id != p.id && ((p.father != null && it.father == p.father) || (p.mother != null && it.mother == p.mother))
        }
        return (shared + named).distinctBy { it.id }
    }

    /**
     * How many generations above the root a person sits: 1 for parents, 2 for
     * grandparents, -1 for a child. Worked out once, by walking up from the
     * root and then back down through everyone else.
     */
    val generations: Map<String, Int> = buildMap {
        val root = byId[Family.ROOT] ?: return@buildMap
        put(root.id, 0)
        var level = listOf(root)
        var depth = 0
        while (level.isNotEmpty() && depth < 12) {
            level.forEach { person ->
                partners(person).forEach { if (it.id !in keys) put(it.id, depth) }
                siblings(person).forEach { if (it.id !in keys) put(it.id, depth) }
            }
            // Partners count too, or a husband's parents would never be reached.
            val wide = (level + level.flatMap(::partners)).distinctBy { it.id }
            val up = wide.flatMap(::parents).filter { it.id !in keys }
            depth++
            up.forEach { put(it.id, depth) }
            level = up
        }
        repeat(12) {
            people.forEach { person ->
                if (person.id !in keys) {
                    val parent = listOfNotNull(person.father, person.mother).firstNotNullOfOrNull { get(it) }
                    if (parent != null) put(person.id, parent - 1)
                }
            }
            people.forEach { person ->
                if (person.id !in keys) {
                    val child = children(person).firstNotNullOfOrNull { get(it.id) }
                    if (child != null) put(person.id, child + 1)
                }
            }
            people.forEach { person ->
                if (person.id !in keys) {
                    val beside = (person.spouses + person.siblingsNamed + person.relatives)
                        .firstNotNullOfOrNull { get(it) }
                    if (beside != null) put(person.id, beside)
                }
            }
        }
    }

    fun generation(id: String): Int = generations[id] ?: 0

    /** Everyone this person descends from, however far back, by id. */
    fun ancestorsOf(p: Person): Set<String> {
        val found = LinkedHashSet<String>()
        val todo = ArrayDeque(parents(p))
        while (todo.isNotEmpty()) {
            val up = todo.removeFirst()
            if (found.add(up.id)) todo += parents(up)
        }
        return found
    }

    val withPictures: Int get() = people.count { it.hasPicture }
}

object Family {

    const val ROOT = "me"

    /**
     * Where the TVs look for a newer tree: the default branch's copy of the
     * asset, then main, in case the branch is ever renamed. Tried in order,
     * and the first one that answers with a tree wins.
     */
    val URLS = listOf(
        "https://raw.githubusercontent.com/maxgen1-alt/Mytv/claude/chromecast-app-launcher-v0ltwe/app/src/main/assets/family.json",
        "https://raw.githubusercontent.com/maxgen1-alt/Mytv/main/app/src/main/assets/family.json",
    )

    /** The photographs that ship inside the app, by the name used in family.json. */
    internal val photosByName: Map<String, Int> = mapOf(
        "beniamin" to R.drawable.fam_beniamin,
        "berta" to R.drawable.fam_berta,
        "eric" to R.drawable.fam_eric,
        "fanya" to R.drawable.fam_fanya,
        "iosif" to R.drawable.fam_iosif,
        "izrail" to R.drawable.fam_izrail,
        "lyubov" to R.drawable.fam_lyubov,
        "rita" to R.drawable.fam_rita,
        "shlema_freida" to R.drawable.fam_shlema_freida,
        "sophia" to R.drawable.fam_sophia,
        "tsetsilia" to R.drawable.fam_tsetsilia,
        "volf" to R.drawable.fam_volf,
        "zosya" to R.drawable.fam_zosya,
        "yakov" to R.drawable.fam_yakov,
        "yana" to R.drawable.fam_yana,
        "yelena" to R.drawable.fam_yelena,
        "ilya" to R.drawable.fam_ilya,
        "lora" to R.drawable.fam_lora,
        "luca" to R.drawable.fam_luca,
        "angelica" to R.drawable.fam_angelica,
        "anna_stan" to R.drawable.fam_anna_stan,
        "maksim" to R.drawable.fam_maksim,
        "kirill" to R.drawable.fam_kirill,
        "landyn" to R.drawable.fam_landyn,
        "danil" to R.drawable.fam_danil,
        "dylan" to R.drawable.fam_dylan,
        "max" to R.drawable.fam_max,
        "lennox" to R.drawable.fam_lennox,
        "alla" to R.drawable.fam_alla,
        "alik" to R.drawable.fam_alik,
        "slava" to R.drawable.fam_slava,
        "valya" to R.drawable.fam_valya,
        "zhanna" to R.drawable.fam_zhanna,
        "zoya" to R.drawable.fam_zoya,
    )

    /** The tree on screen. Replaced when a newer family.json arrives. */
    var tree by mutableStateOf(Tree(emptyList()))
        internal set

    /** The date written in the file the screen is showing. */
    var updated by mutableStateOf("")
        internal set

    /** Reads a family.json. Returns null if it is not a tree, so a bad fetch cannot empty the screen. */
    fun parse(json: String): Pair<Tree, String>? = runCatching {
        val root = JSONObject(json)
        val people = root.getJSONArray("people").let { array ->
            (0 until array.length()).map { person(array.getJSONObject(it)) }
        }
        if (people.none { it.id == ROOT }) return null
        Tree(people) to root.optString("updated")
    }.getOrNull()

    private fun person(o: JSONObject) = Person(
        id = o.getString("id"),
        name = o.getString("name"),
        branch = Branch.of(o.optString("branch")),
        living = o.optBoolean("living"),
        father = o.optStringOrNull("father"),
        mother = o.optStringOrNull("mother"),
        spouses = o.strings("spouses"),
        siblingsNamed = o.strings("siblingsNamed"),
        relatives = o.strings("relatives"),
        years = o.optString("years"),
        place = o.optString("place"),
        facts = o.strings("facts"),
        photo = o.optStringOrNull("photo"),
        photoShared = o.optBoolean("photoShared"),
        near = o.optBoolean("near"),
        photoUrl = o.optStringOrNull("photoUrl"),
    )

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun JSONObject.strings(key: String): List<String> {
        val array: JSONArray = optJSONArray(key) ?: return emptyList()
        return (0 until array.length()).map { array.getString(it) }
    }
}
