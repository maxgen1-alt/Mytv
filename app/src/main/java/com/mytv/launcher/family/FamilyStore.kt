package com.mytv.launcher.family

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Keeps the tree up to date without a new version of the app.
 *
 * On opening the screen: whichever we already have, the copy inside the app or
 * the one downloaded last time, goes up straight away. Then we ask GitHub for
 * the current family.json, and if it has changed the screen quietly swaps to
 * it. Adding a name is editing that one file and committing it.
 *
 * A download that is broken, truncated or not a tree is thrown away, so a bad
 * file on the internet can never empty the family tree on the TV.
 */
object FamilyStore {

    private const val CACHE = "family.json"

    private val http by lazy {
        OkHttpClient.Builder()
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    @Volatile private var loaded = false

    /** Puts a tree on screen immediately, from the download cache or the bundled copy. */
    fun loadLocal(context: Context) {
        if (loaded && Family.tree.people.isNotEmpty()) return
        val cached = runCatching { File(context.filesDir, CACHE).takeIf { it.exists() }?.readText() }.getOrNull()
        val bundled = runCatching { context.assets.open(CACHE).bufferedReader().use { it.readText() } }.getOrNull()
        // The copy inside a freshly installed app can be newer than an old download.
        val best = listOfNotNull(cached, bundled).mapNotNull(Family::parse).maxByOrNull { it.second }
        if (best != null) {
            Family.tree = best.first
            Family.updated = best.second
            loaded = true
        }
    }

    /** Asks GitHub for a newer tree. Quiet about failures: the TV is often offline. */
    suspend fun refresh(context: Context) = withContext(Dispatchers.IO) {
        var body: String? = null
        var parsed: Pair<Tree, String>? = null
        for (url in Family.URLS) {
            body = runCatching {
                http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (!response.isSuccessful) null else response.body?.string()
                }
            }.getOrNull()
            parsed = body?.let(Family::parse)
            if (parsed != null) break
        }
        if (body == null || parsed == null) return@withContext
        if (parsed.second <= Family.updated && parsed.first.people.size == Family.tree.people.size) return@withContext

        runCatching { File(context.filesDir, CACHE).writeText(body) }
        Family.tree = parsed.first
        Family.updated = parsed.second
    }
}
