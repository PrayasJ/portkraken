package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.Helpers
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.security.MessageDigest

class HelpersTest {
    @get:Rule val folder = TemporaryFolder()

    private val built = File("../helpers")

    @Test fun `the files to publish are the ones the app expects`() = Helpers.Program.entries.forEach { program ->
        val hash = MessageDigest.getInstance("SHA-256").digest(File(built, program.file).readBytes()).joinToString("") { "%02x".format(it) }
        assertEquals(program.file, program.sha256, hash)
    }

    @Test fun `one that is here is used without the network, another is not`() {
        val store = folder.newFolder()
        // Nothing listens there.
        val helpers = Helpers(store, OkHttpClient(), "http://127.0.0.1:1")
        val program = Helpers.Program.LINK
        val kept = File(store, "${program.sha256.take(16)}/${program.file}")
        File(built, program.file).copyTo(kept)
        assertEquals(kept, helpers.get(program))
        kept.writeText("something else")
        assertThrows(IOException::class.java) { helpers.get(program) }
    }
}
