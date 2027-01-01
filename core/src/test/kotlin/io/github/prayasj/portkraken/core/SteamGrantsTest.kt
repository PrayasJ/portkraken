package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.steam.SteamDepot
import io.github.prayasj.portkraken.core.steam.SteamGrants
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SteamGrantsTest {
    private val chosen = listOf(SteamDepot(11) to 1L, SteamDepot(22, fromApp = 20) to 2L)

    private fun granted(required: Boolean = false, allowed: Set<Pair<Int, Int>>) = runBlocking {
        SteamGrants.granted(10, chosen, required) { app, depot, _ -> "ok".takeIf { app to depot.id in allowed } }
            ?.map { it.appId to it.depot.id }
    }

    @Test fun refusedBorrowedDepotIsLeftOut() = assertEquals(listOf(10 to 11), granted(allowed = setOf(10 to 11)))

    @Test fun borrowedDepotCanBeGrantedUnderItsOwnApp() = assertEquals(listOf(10 to 11, 20 to 22), granted(allowed = setOf(10 to 11, 20 to 22)))

    @Test fun refusedGameIsNotOwned() = assertNull(granted(allowed = setOf(20 to 22)))

    @Test fun aPortNeedsEveryDepotItNames() = assertNull(granted(required = true, allowed = setOf(10 to 11)))
}
