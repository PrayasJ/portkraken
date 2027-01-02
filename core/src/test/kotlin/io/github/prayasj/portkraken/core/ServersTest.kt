package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.net.Servers
import kotlin.test.Test
import kotlin.test.assertEquals

class ServersTest {
    @Test
    fun joinsNamesWithOneSlash() {
        assertEquals("https://x.example/files/version.json", Servers.url("https://x.example/files/", "/version.json"))
        assertEquals("https://x.example/version.json", Servers.url("https://x.example", "version.json"))
    }
}
