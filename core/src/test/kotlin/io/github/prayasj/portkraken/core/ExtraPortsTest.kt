package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.catalog.CatalogParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExtraPortsTest {
    private fun port(id: String, game: String, repo: String, app: String) =
        """{"id":"$id","name":"$game","game":"$game","original_platform":"pc","type":"decomp","requirements":{"abi":["arm64-v8a"],"min_sdk":26},"forks":[{"repo":"$repo","package":"$app","asset_pattern":".*"}]}"""

    private fun catalog(vararg ports: String) = CatalogParser.parse("""{"schema_version":1,"generated_at":"2026-12-26T00:00:00Z","ports":[${ports.joinToString()}]}""")

    @Test fun `only what the catalog lacks is added`() {
        val all = catalog(port("a", "Game: One", "x/one", "app.one")).with(
            catalog(port("pk-1", "Other", "X/One", "app.a"), port("pk-2", "game one", "y/b", "app.b"), port("pk-3", "Third", "y/c", "app.one"), port("pk-4", "New", "y/d", "app.d")).ports,
        )
        assertEquals(listOf("a", "pk-4"), all.ports.map { it.id })
        assertEquals(listOf(false, true), all.ports.map { it.own })
    }

    @Test fun `every port in the shipped list can be checked before it is installed`() {
        val file = listOf("../app/src/main/assets/extra-ports.json", "app/src/main/assets/extra-ports.json").map(::File).first { it.exists() }
        val ports = CatalogParser.parse(file.readText()).ports
        assertTrue(ports.size > 40)
        assertEquals(ports.size, ports.map { it.id }.toSet().size)
        ports.forEach { p ->
            val fork = p.forks.single()
            val asset = fork.release!!.asset!!
            assertTrue(p.id, p.id.startsWith("pk-") && asset.url.startsWith("https://github.com/${fork.repo}/releases/download/"))
            assertTrue(p.id, asset.sha256!!.length == 64 && fork.signerSha256!!.length == 64 && !fork.packageName.isNullOrEmpty())
        }
    }
}
