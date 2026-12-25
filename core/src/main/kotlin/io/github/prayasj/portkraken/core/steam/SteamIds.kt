package io.github.prayasj.portkraken.core.steam

/**
 * The Steam game of ports whose catalog entry doesn't say (`steam`, which always wins), by port id.
 * Only where the port's own instructions take Steam's version of that very game: Resident Evil 2's
 * port wants GOG's, for one, and Steam only has the remake.
 */
object SteamIds {
    val GAMES: Map<String, Long> = mapOf(
        "anno-mutationem-android" to 1368030L,
        "atmarecomp" to 382900L,
        "batman-arkham-asylum-recomp" to 35140L,
        "batmanarkhamcityrecomp" to 200260L,
        "brc-android-port-touch" to 1353230L,
        "cairn-for-android" to 1588550L,
        "dishonored-android" to 205100L,
        "dmc-recomp" to 220440L,
        "drae-udg-recomp" to 555950L,
        "ff7-recomp" to 3837340L,
        "gish" to 9500L,
        "hard-reset-recompilated" to 407810L,
        "isat-android" to 1677310L,
        "kenshidroid" to 233860L,
        "leap-of-fate" to 363420L,
        "mafia2-re" to 50130L,
        "omorids" to 1150690L,
        "open-grimdawn-android" to 219990L,
        "openxiii" to 1170760L,
        "ori-bf-android" to 387290L,
        "party-port" to 4108000L,
        "rf3s-android" to 2243710L,
        "rf4s-android" to 1580240L,
        "risen-recomp" to 40300L,
        "sosawl-android" to 2111170L,
        "sottr-android" to 750920L,
        "spiderman-android" to 1817070L,
        "thor-raider-4-6" to 2525380L,
        "ufo-50" to 1147860L,
        "underdroid" to 391540L,
        "void-stranger" to 2121980L,
        "zeroranger" to 809020L,
    )
}
