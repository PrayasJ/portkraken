package app.amphora.sdk.internal.driver

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Runs `src/test/native/pace_test.c`, a made-up game and screen for `cpp/pace.h`, where there is a C compiler. */
class PaceTest {
    @Test fun `pictures are evenly spaced at the fastest rate the game holds`() {
        val compiler = listOf("/usr/bin/cc", "/usr/bin/clang", "/usr/bin/gcc").firstOrNull { File(it).canExecute() }
        assumeTrue("no C compiler", compiler != null)
        val program = File.createTempFile("pace", "")
        try {
            assertEquals("", run(compiler!!, "-Isrc/main/cpp", "src/test/native/pace_test.c", "-o", program.path).second)
            val (code, said) = run(program.path)
            assertEquals(said, 0, code)
        } finally {
            program.delete()
        }
    }

    private fun run(vararg command: String): Pair<Int, String> {
        val process = ProcessBuilder(*command).redirectErrorStream(true).start()
        val said = process.inputStream.bufferedReader().readText()
        return process.waitFor() to said
    }
}
