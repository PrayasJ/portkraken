package io.github.prayasj.portkraken.core.steam

import io.github.prayasj.portkraken.core.catalog.PcFiles
import io.github.prayasj.portkraken.core.download.DownloadPlan
import io.github.prayasj.portkraken.core.download.PlannedFile
import io.github.prayasj.portkraken.core.sources.PcEntry
import io.github.prayasj.portkraken.core.sources.PcFilesPlan
import java.util.Locale

/** One license of the account (a Steam package), as Steam lists it after signing in. */
data class SteamLicense(val packageId: Int, val ownerAccountId: Int)

/**
 * The games of the player's Steam account, from its licenses. Licenses another account owns are left
 * out here: what the Steam family shares is asked of Steam itself.
 */
object SteamLibrary {
    fun ownedApps(licenses: List<SteamLicense>, accountId: Int, appsOfPackage: Map<Int, List<Int>>): Set<Int> =
        licenses.filter { it.ownerAccountId == 0 || it.ownerAccountId == accountId }
            .flatMap { appsOfPackage[it.packageId].orEmpty() }
            .toSortedSet()
}

/** A depot of an app, from its PICS "depots" section. */
data class SteamDepot(
    val id: Int,
    /** "windows", "linux", "macos"; empty for every OS. */
    val oslist: Set<String> = emptySet(),
    /** The language of a language-only depot ("spanish"), or null. */
    val language: String? = null,
    /** Manifest id by branch ("public", "beta"...). */
    val manifests: Map<String, Long> = emptyMap(),
    /** Only for 64-bit or other architectures, when Steam says so. */
    val osarch: String? = null,
    /**
     * Shared redistributables that Steam installs once for every game: skipped. A depot only borrowed
     * from another app (Rockstar's launcher, in its games) is part of the game and isn't marked so.
     */
    val sharedInstall: Boolean = false,
    /** The app a borrowed depot belongs to. */
    val fromApp: Int? = null,
    /** The DLC whose license the depot needs: taken only when the account owns that DLC. */
    val dlcAppId: Int? = null,
    /** What it takes unpacked, as far as Steam says. */
    val bytes: Long = 0,
)

object SteamGrants {
    /**
     * What Steam grants of [chosen]: [open] is asked under the game, then under the app a depot is borrowed
     * from, and answers null when Steam refuses. A refused depot is left out, as Steam's own client leaves
     * out what an account's licenses don't have. Null when Steam refuses all of the game's own depots,
     * or any of them when every one is [required].
     */
    suspend fun <T : Any> granted(
        appId: Int, chosen: List<Pair<SteamDepot, Long>>, required: Boolean, open: suspend (app: Int, depot: SteamDepot, manifest: Long) -> T?,
    ): List<Granted<T>>? {
        val got = chosen.mapNotNull { (depot, manifest) ->
            listOfNotNull(appId, depot.fromApp).distinct().firstNotNullOfOrNull { app -> open(app, depot, manifest)?.let { Granted(app, depot, manifest, it) } }
        }
        val own = chosen.count { it.first.fromApp == null }
        return when {
            required && got.size < chosen.size -> null
            got.isEmpty() || own > 0 && got.none { it.depot.fromApp == null } -> null
            else -> got
        }
    }

    data class Granted<T>(val appId: Int, val depot: SteamDepot, val manifest: Long, val opened: T)
}

/** A branch of an app (public, betas). */
data class SteamBranch(val name: String, val passwordRequired: Boolean = false)

sealed interface DepotChoice {
    data class Ok(val depots: List<Pair<SteamDepot, Long>>) : DepotChoice
    /** The branch doesn't exist. */
    data class NoBranch(val branch: String) : DepotChoice
    /** The branch needs a password: not supported. */
    data class PasswordBranch(val branch: String) : DepotChoice
    /** No depot for that system. */
    data class NoDepots(val os: String) : DepotChoice
    /** The catalog's depots need DLC the account doesn't own. */
    data class MissingDlc(val appIds: List<Int>) : DepotChoice
}

/**
 * Which depots to download for a port: those for the build the port takes (Windows unless
 * pc_files says Linux; "any" is Windows), with those of the DLC in [ownedApps] after the game's own
 * (expansions such as Isaac's Repentance+ are DLC depots of the same app), the system's language when there's a depot for it (else
 * English), or exactly the catalog's `steam.depots`; on the catalog's branch (public by default).
 */
object SteamDepots {
    /**
     * What a depot takes to download, of the two sizes Steam gives; 0 when it gives none. For some older
     * games the first is nonsense (thousands of GB), and nothing is bigger packed than unpacked.
     */
    fun downloadSize(download: Long?, unpacked: Long?): Long =
        listOfNotNull(download, unpacked).filter { it > 0 }.minOrNull() ?: 0

    fun choose(
        depots: List<SteamDepot>,
        branches: List<SteamBranch>,
        build: String?,
        language: String,
        branch: String?,
        fixed: List<Int>?,
        ownedApps: Set<Int> = emptySet(),
        /** DLC of the player's that stay out. */
        skip: Set<Int> = emptySet(),
    ): DepotChoice {
        val wantedBranch = branch?.takeIf { it.isNotBlank() } ?: "public"
        val info = branches.firstOrNull { it.name.equals(wantedBranch, ignoreCase = true) }
        if (wantedBranch != "public" && info == null) return DepotChoice.NoBranch(wantedBranch)
        if (info?.passwordRequired == true) return DepotChoice.PasswordBranch(wantedBranch)
        val os = if (build == "linux") "linux" else "windows"
        fun manifestOf(d: SteamDepot) = d.manifests[wantedBranch] ?: d.manifests.entries.firstOrNull { it.key.equals(wantedBranch, true) }?.value
        if (!fixed.isNullOrEmpty()) {
            val chosen = fixed.mapNotNull { id -> depots.firstOrNull { it.id == id }?.let { d -> manifestOf(d)?.let { d to it } } }
            val missing = chosen.mapNotNull { it.first.dlcAppId }.filter { it !in ownedApps }.distinct()
            if (missing.isNotEmpty()) return DepotChoice.MissingDlc(missing)
            return if (chosen.isEmpty()) DepotChoice.NoDepots(os) else DepotChoice.Ok(chosen)
        }
        val usable = depots.filter { !it.sharedInstall && (it.dlcAppId == null || it.dlcAppId in ownedApps && it.dlcAppId !in skip) && manifestOf(it) != null }
            .filter { it.oslist.isEmpty() || os in it.oslist.map { o -> o.lowercase(Locale.ROOT) } }
            .filter { it.osarch == null || it.osarch == "64" }
        // The game's own depots first, then its DLC: a file in both is the DLC's (the last one wins).
        val base = usable.filter { it.language == null }.sortedBy { if (it.dlcAppId == null) 0 else 1 }
        val languages = usable.filter { it.language != null }
        val lang = language.lowercase(Locale.ROOT)
        val languageDepot = languages.firstOrNull { it.language.equals(lang, true) } ?: languages.firstOrNull { it.language.equals("english", true) }
        val chosen = (base + listOfNotNull(languageDepot)).map { it to manifestOf(it)!! }
        return if (chosen.isEmpty()) DepotChoice.NoDepots(os) else DepotChoice.Ok(chosen)
    }

    /** The languages of [depots] for Windows, by their code, and the bytes of each owned DLC, by its number. */
    fun options(depots: List<SteamDepot>, ownedApps: Set<Int>): Pair<List<String>, Map<Int, Long>> {
        val usable = depots.filter { !it.sharedInstall && it.manifests.isNotEmpty() && (it.oslist.isEmpty() || "windows" in it.oslist) }
        val languages = usable.mapNotNull { d -> d.language?.lowercase(Locale.ROOT)?.let { name -> LANGUAGES.entries.firstOrNull { it.value == name }?.key } }.distinct().sorted()
        val dlc = usable.filter { it.dlcAppId != null && it.dlcAppId in ownedApps }.groupBy { it.dlcAppId!! }.mapValues { (_, all) -> all.sumOf { it.bytes } }
        return languages to dlc
    }

    /** Steam's names, by the codes others use. */
    private val LANGUAGES = mapOf(
        "en" to "english", "es" to "spanish", "es-419" to "latam", "fr" to "french", "de" to "german", "pt" to "portuguese", "pt-br" to "brazilian", "it" to "italian",
        "ru" to "russian", "pl" to "polish", "ja" to "japanese", "ko" to "koreana", "zh" to "schinese", "zh-tw" to "tchinese", "ar" to "arabic", "bg" to "bulgarian",
        "cs" to "czech", "da" to "danish", "nl" to "dutch", "fi" to "finnish", "el" to "greek", "hu" to "hungarian", "id" to "indonesian", "no" to "norwegian",
        "ro" to "romanian", "sv" to "swedish", "th" to "thai", "tr" to "turkish", "uk" to "ukrainian", "vi" to "vietnamese",
    )

    /** Steam's language name for an Android/Java language code. */
    fun steamLanguage(code: String): String = code.lowercase(Locale.ROOT).replace('_', '-').let { LANGUAGES[it] ?: LANGUAGES[it.substringBefore('-')] ?: "english" }
}

/** A file of a depot's manifest: its path in the game's folder (with `/`), size and SHA-1. */
data class SteamManifestFile(val depotId: Int, val manifestId: Long, val path: String, val size: Long, val sha1: String?)

/**
 * The plan for a port's file from the player's Steam: the manifests' files that pc_files includes
 * (rooted at root_marker), each with a ref its source turns into chunks.
 */
object SteamPlanner {
    fun plan(key: String, label: String, appId: Int, files: List<SteamManifestFile>, pc: PcFiles?, appOfDepot: Map<Int, Int> = emptyMap()): DownloadPlan {
        val byPath = files.associateBy { it.path.replace('\\', '/') }
        val copy = PcFilesPlan.plan(byPath.values.map { PcEntry(it.path.replace('\\', '/'), it.size) }, pc)
        val planned = copy.items.map { item ->
            val f = byPath.getValue(item.source)
            PlannedFile(path = item.target, size = f.size, sha1 = f.sha1, ref = ref(appOfDepot[f.depotId] ?: appId, f.depotId, f.manifestId, f.path))
        }
        return DownloadPlan(key, SOURCE, label, planned)
    }

    const val SOURCE = "steam"

    fun ref(appId: Int, depotId: Int, manifestId: Long, path: String) = "$appId:$depotId:$manifestId:$path"

    data class Ref(val appId: Int, val depotId: Int, val manifestId: Long, val path: String)

    fun parseRef(ref: String): Ref? {
        val parts = ref.split(':', limit = 4)
        if (parts.size != 4) return null
        return Ref(parts[0].toIntOrNull() ?: return null, parts[1].toIntOrNull() ?: return null, parts[2].toLongOrNull() ?: return null, parts[3])
    }
}

/** A chunk of a file in a manifest: where it goes, how big it is uncompressed. */
data class SteamChunkSpan(val offset: Long, val length: Int)

object SteamChunks {
    /**
     * Where to carry on writing a file of [chunks] that already has [have] bytes: the index of the
     * first chunk not fully written and the offset it starts at (chunks are whole or redone).
     */
    fun resumeAt(chunks: List<SteamChunkSpan>, have: Long): Pair<Int, Long> {
        val sorted = chunks.sortedBy { it.offset }
        for ((i, c) in sorted.withIndex()) {
            if (c.offset + c.length > have) return i to c.offset
        }
        return sorted.size to (sorted.lastOrNull()?.let { it.offset + it.length } ?: 0)
    }
}
