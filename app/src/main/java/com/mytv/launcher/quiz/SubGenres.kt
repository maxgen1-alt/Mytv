package com.mytv.launcher.quiz

import com.mytv.launcher.ang.AngItem

/**
 * A kind within a genre ("Reality" → "Dating"). TMDB has no such genres, so it's found by
 * [keywords] (TMDB's tags, exact names), and recognised by those, by [genres], or by [words] in the
 * description, because brand-new titles are often not tagged yet.
 */
class SubGenre(val option: Option, val keywords: List<String>, val words: List<String> = emptyList(), val genres: Set<Int> = emptySet()) {
    private val wordRegex = words.takeIf { it.isNotEmpty() }
        ?.let { Regex("\\b(" + it.joinToString("|") { w -> Regex.escape(w) } + ")", RegexOption.IGNORE_CASE) }

    /** [tags]: the title's TMDB keywords, once known. */
    fun matches(i: AngItem, tags: Set<String>): Boolean =
        keywords.any { it in tags } || i.genres.any { it in genres } || wordRegex?.containsMatchIn(i.title + " " + i.overview) == true
}

/** The follow-up question each genre gets. */
class FollowUp(val title: String, val subs: List<SubGenre>)

object SubGenres {
    private fun sub(id: String, emoji: String, label: String, keywords: String, words: String = "", genres: Set<Int> = emptySet()) =
        SubGenre(Option(id, emoji, label), keywords.split(",").map { it.trim() }, words.split(",").map { it.trim() }.filter { it.isNotEmpty() }, genres)

    val byGenre: Map<String, FollowUp> = mapOf(
        "comedy" to FollowUp("What kind of funny?", listOf(
            sub("sitcom", "🛋️", "Sitcom", "sitcom", "sitcom"),
            sub("romcom", "💞", "Rom-com", "romantic comedy, romance", "romantic comedy, rom-com", setOf(10749)),
            sub("darkcomedy", "🖤", "Dark comedy", "dark comedy, black comedy", "dark comedy, darkly"),
            sub("workplace", "💼", "Workplace", "workplace comedy, workplace, office", "workplace, coworkers, office"),
            sub("spoof", "🥸", "Spoof & satire", "satire, parody, spoof, mockumentary", "satire, parody, spoof, mockumentary"),
            sub("buddy", "🤜", "Buddies & friends", "buddy, buddy comedy, friendship, buddy cop", "best friends, buddies, unlikely duo"),
            sub("dramedy", "🎭", "Funny but sad", "dramedy, comedy drama", "bittersweet", setOf(18)),
            sub("standup", "🎤", "Stand-up", "stand-up comedy", "stand-up, comedy special"),
        )),
        "drama" to FollowUp("What kind of drama?", listOf(
            sub("familydrama", "🏠", "Family drama", "family drama, family relationships, dysfunctional family, family", "family, siblings, estranged"),
            sub("legal", "⚖️", "Lawyers & courtrooms", "lawyer, courtroom, courtroom drama, legal drama, trial", "lawyer, attorney, courtroom, trial"),
            sub("medical", "🩺", "Medical", "medical drama, hospital, doctor", "hospital, doctors, surgeon, nurse"),
            sub("power", "👑", "Money & power", "wealth, power, billionaire, corporate, business, politics, political drama", "billionaire, dynasty, empire, politic, wealthy"),
            sub("period", "🕯️", "Period piece", "period drama, costume drama, 19th century, victorian england, regency era", "century, victorian, regency", setOf(36)),
            sub("truestory", "📰", "Based on a true story", "based on true story, biography", "true story, real-life, biopic"),
            sub("teen", "🎒", "Teens & coming of age", "coming of age, teen drama, high school, teenager", "teen, high school, coming-of-age"),
            sub("tearjerker", "😭", "Tearjerker", "grief, tearjerker, loss of loved one, terminal illness", "grief, terminal, mourning"),
        )),
        "thriller" to FollowUp("What kind of thriller?", listOf(
            sub("psych", "🧠", "Psychological", "psychological thriller, psychological, paranoia, obsession", "obsess, paranoi, psychological"),
            sub("spy", "🕶️", "Spies", "spy, espionage, cia, spy thriller, undercover", "spy, cia, mi6, espionage, undercover, secret agent"),
            sub("serialkiller", "🔪", "Serial killer", "serial killer, murder", "serial killer, killer"),
            sub("conspiracy", "🕸️", "Conspiracy & politics", "conspiracy, political thriller, cover-up, corruption", "conspiracy, cover-up, president"),
            sub("domestic", "🏡", "Secrets next door", "dark secret, domestic thriller, infidelity, neighbor, missing person", "secret, husband, neighbor, disappear"),
            sub("survivalthriller", "🏔️", "Survival", "survival, hostage, kidnapping, trapped", "survive, trapped, hostage, kidnap"),
            sub("techno", "💻", "Tech gone wrong", "hacker, artificial intelligence (a.i.), surveillance, technology", "hacker, surveillance, technology"),
        )),
        "crime" to FollowUp("What kind of crime?", listOf(
            sub("detective", "🔎", "Detective", "detective, police detective, investigation, private detective", "detective, investigat"),
            sub("whodunit", "🕵️", "Whodunit", "whodunit, murder mystery, amateur sleuth", "whodunit, murder mystery, suspects"),
            sub("mob", "🤌", "Mob & gangs", "mafia, gangster, organized crime, mobster, gang", "mafia, mob, gang, crime family"),
            sub("heist", "💰", "Heist & con artists", "heist, robbery, con artist, bank robbery, scam", "heist, robbery, con artist, thieves, scam"),
            sub("cartel", "🌵", "Drugs & cartels", "drug cartel, cartel, drug trafficking, drug dealer", "cartel, drug"),
            sub("cops", "🚓", "Cops", "police, police procedural, fbi, police corruption", "police, cop, fbi"),
            sub("truecrime", "📁", "True crime", "true crime, based on true story", "true story, real-life, true crime", setOf(99)),
            sub("smalltown", "🌲", "Small town secrets", "small town, missing person, cold case", "small town, disappear, missing"),
        )),
        "action" to FollowUp("What kind of action?", listOf(
            sub("superhero", "🦸", "Superheroes", "superhero, based on comic, super power", "superhero, superpowers"),
            sub("spyaction", "🕶️", "Spies & assassins", "spy, assassin, hitman, secret agent", "spy, assassin, hitman, agent"),
            sub("military", "🎖️", "Military", "military, soldier, special forces, navy seals, us army", "military, soldier, special forces, navy seal"),
            sub("martial", "🥋", "Martial arts", "martial arts, kung fu, samurai, fighter", "martial arts, kung fu, samurai"),
            sub("quest", "🗺️", "Big adventure", "adventure, quest, treasure hunt, expedition, treasure", "adventure, treasure, quest, journey", setOf(12)),
            sub("revenge", "😤", "Revenge", "revenge, vigilante, one man army", "revenge, vigilante, avenge"),
            sub("disaster", "🌋", "Disaster", "disaster, disaster movie, natural disaster, survival", "disaster, earthquake, catastroph"),
            sub("cars", "🏎️", "Cars & chases", "car chase, car race, street race, racing", "race, getaway driver, street racing"),
        )),
        "scifi" to FollowUp("Which world?", listOf(
            sub("space", "🚀", "Space", "space, spacecraft, outer space, space travel, space opera, astronaut", "space, galaxy, astronaut, planet"),
            sub("fantasyworld", "🐉", "Dragons & magic", "magic, sword and sorcery, dragon, high fantasy, fantasy world", "magic, dragon, kingdom, sorcer, wizard"),
            sub("dystopia", "🏚️", "Dystopia & apocalypse", "dystopia, post-apocalyptic future, post-apocalyptic, apocalypse", "dystopia, apocalyp, survivors"),
            sub("timetravel", "⏳", "Time travel", "time travel, time loop, parallel world, multiverse, alternate history", "time travel, time loop, alternate, parallel"),
            sub("aliens", "👽", "Aliens", "alien, alien invasion, extraterrestrial", "alien, extraterrestrial, invasion"),
            sub("ai", "🤖", "Robots & AI", "robot, artificial intelligence (a.i.), android, cyberpunk, virtual reality", "robot, artificial intelligence, android, virtual"),
            sub("supernatural", "🧛", "Vampires & supernatural", "vampire, supernatural, werewolf, witch, demon", "vampire, supernatural, werewolf, witch, demon"),
        )),
        "horror" to FollowUp("How do you like your scares?", listOf(
            sub("slasher", "🔪", "Slasher", "slasher, serial killer, masked killer", "slasher, masked, killer"),
            sub("haunted", "🏚️", "Ghosts & haunted houses", "ghost, haunted house, haunting, paranormal", "ghost, haunt, paranormal"),
            sub("possession", "😈", "Demons & possession", "demon, possession, demonic possession, exorcism, occult", "demon, possess, exorcis, occult"),
            sub("psychhorror", "🧠", "Gets in your head", "psychological horror, psychological thriller, folk horror, cult", "cult, psychological, paranoi"),
            sub("monsters", "👹", "Monsters & creatures", "monster, creature, creature feature, vampire, werewolf", "monster, creature, vampire, werewolf"),
            sub("zombies", "🧟", "Zombies", "zombie, zombie apocalypse, undead", "zombie, undead, infected"),
            sub("funnyhorror", "🤡", "Scary but funny", "horror comedy, dark comedy", "", setOf(35)),
        )),
        "romance" to FollowUp("What kind of love story?", listOf(
            sub("romcomlove", "😂", "Rom-com", "romantic comedy", "romantic comedy, rom-com", setOf(35)),
            sub("enemies", "🔥", "Enemies to lovers", "enemies to lovers, opposites attract, fake dating, fake marriage, rivalry", "rival, enemies, pretend, opposites"),
            sub("periodlove", "🎩", "Period romance", "period drama, regency era, costume drama, 19th century", "century, regency, duke", setOf(36)),
            sub("teenlove", "🏫", "Young love", "teen romance, first love, high school, coming of age, college", "teen, high school, first love, college"),
            sub("triangle", "💔", "Messy & complicated", "love triangle, affair, infidelity, forbidden love, ex-lover", "affair, torn between, triangle, forbidden"),
            sub("weepy", "😭", "Have tissues ready", "tragic love, tearjerker, terminal illness, romantic drama, grief", "terminal, tragic, grief"),
            sub("holiday", "🎄", "Holiday romance", "christmas, holiday, christmas romance, vacation", "christmas, holiday, vacation"),
        )),
        "doc" to FollowUp("What are we learning about?", listOf(
            sub("truecrimedoc", "🔪", "True crime", "true crime, murder, crime, serial killer", "murder, crime, killer", setOf(80)),
            sub("nature", "🦁", "Nature & animals", "nature, wildlife, animals, nature documentary, ocean", "wildlife, nature, animals, planet, ocean"),
            sub("sportsdoc", "🏆", "Sports", "sports documentary, sports, football (soccer), basketball, athlete", "athlete, team, season, championship, coach"),
            sub("musicdoc", "🎸", "Music & celebrities", "music documentary, musician, celebrity, singer, concert", "music, singer, band, star, album", setOf(10402)),
            sub("historydoc", "🏛️", "History", "history, world war ii, historical documentary", "history, war, century", setOf(36, 10752)),
            sub("scandal", "💸", "Scams & scandals", "scam, fraud, scandal, cult, corruption", "scam, fraud, scandal, cult, con artist"),
            sub("fooddoc", "🍜", "Food & travel", "food, cooking, chef, travel, restaurant", "food, chef, travel, cuisine, restaurant"),
            sub("science", "🔬", "Science & tech", "science, technology, space, medicine", "science, technology, space, universe"),
        )),
        "reality" to FollowUp("What kind of reality TV?", listOf(
            sub("dating", "🌹", "Dating show", "dating show, dating competition, dating, matchmaking", "dating, singles, find love, soulmate, couples"),
            sub("competition", "🏆", "Competition", "reality competition, competition, challenge, elimination", "compete, competition, contestants, challenge, eliminat"),
            sub("cooking", "🍳", "Cooking & baking", "cooking, cooking competition, baking, chef, food", "cook, chef, baker, baking, kitchen, culinary"),
            sub("dramareality", "🍷", "Rich people drama", "docusoap, celebrity, socialite, housewife, luxury", "housewives, glamorous, socialite, luxur, wealthy, celebrity"),
            sub("homes", "🏡", "Homes & real estate", "home renovation, real estate, interior design, house", "renovat, real estate, home, designer, realtor"),
            sub("survivalreality", "🏝️", "Survival & strategy", "survival, survival show, strategy, island, wilderness", "survive, survival, island, wilderness, strateg, traitor"),
            sub("talent", "🎤", "Singing, dance & talent", "talent show, singing competition, dance competition, singing, dance", "singing, singer, dance, talent"),
            sub("makeover", "💄", "Fashion & makeovers", "makeover, fashion, drag queen, beauty, fashion design", "makeover, fashion, drag, style, beauty"),
        )),
        "sports" to FollowUp("Which sport?", listOf(
            sub("basketball", "🏀", "Basketball", "basketball, nba", "basketball, nba"),
            sub("soccer", "⚽", "Soccer", "football (soccer), soccer, world cup", "soccer, football club, premier league"),
            sub("nfl", "🏈", "Football", "american football, nfl (national football league), american football player", "nfl, quarterback, american football, football team"),
            sub("boxing", "🥊", "Boxing & fighting", "boxing, boxer, mixed martial arts, wrestling", "boxing, boxer, mma, wrestl, fighter"),
            sub("baseball", "⚾", "Baseball", "baseball, baseball player", "baseball"),
            sub("racing", "🏎️", "Racing", "car race, formula one (f1), racing, nascar, motorsport", "racing, formula 1, race car, nascar"),
            sub("underdog", "💪", "Underdog story", "underdog, sports team, inspirational, coach", "underdog, against all odds, coach"),
        )),
        "history" to FollowUp("Which era?", listOf(
            sub("ww2", "🪖", "World wars", "world war ii, world war i, nazi, holocaust (shoah)", "world war, nazi, d-day"),
            sub("ancient", "🏛️", "Ancient worlds", "ancient rome, ancient greece, roman empire, gladiator, viking, ancient world", "rome, roman, gladiator, viking, ancient, pharaoh"),
            sub("royals", "👑", "Kings & queens", "royalty, king, queen, monarchy, royal family, medieval, british royal family", "king, queen, throne, royal, crown"),
            sub("western", "🤠", "Wild West", "western, wild west, cowboy, frontier", "western, cowboy, frontier, outlaw", setOf(37)),
            sub("modernwar", "🚁", "Modern war", "vietnam war, iraq war, afghanistan war (2001-2021), military, cold war", "vietnam, iraq, afghanistan, cold war"),
            sub("realpeople", "📜", "Real people", "biography, based on true story, historical figure", "true story, real-life, biopic"),
        )),
        "animation" to FollowUp("What kind of animation?", listOf(
            sub("adultanim", "🍺", "For grown-ups", "adult animation, adult", "adult"),
            sub("anime", "🍥", "Anime", "anime, based on manga", "anime, manga"),
            sub("familyanim", "🧸", "Family", "family, friendship, talking animal", "", setOf(10751)),
            sub("actionanim", "⚔️", "Action & fantasy", "superhero, magic, adventure, based on video game", "", setOf(28, 12, 14, 10759, 10765)),
            sub("comedyanim", "😂", "Just funny", "satire, sitcom, cartoon", "", setOf(35)),
        )),
        "family" to FollowUp("What kind of family night?", listOf(
            sub("familyadventure", "🗺️", "Adventure", "adventure, quest, treasure hunt", "adventure, quest, journey", setOf(12, 10759)),
            sub("familymagic", "🪄", "Magic & fantasy", "magic, fairy tale, fantasy world, witch", "magic, fairy tale, enchanted", setOf(14, 10765)),
            sub("familyanimated", "🎨", "Animated", "cartoon, computer animation", "", setOf(16)),
            sub("familyfunny", "😂", "Funny", "family comedy, slapstick", "", setOf(35)),
            sub("animals", "🐶", "Animals", "dog, animals, horse, talking animal, human animal relationship", "dog, animal, horse, puppy"),
            sub("christmas", "🎄", "Holidays", "christmas, holiday, santa claus", "christmas, holiday, santa"),
        )),
    )

    fun of(genreId: String?): List<SubGenre> = byGenre[genreId]?.subs.orEmpty()
}
