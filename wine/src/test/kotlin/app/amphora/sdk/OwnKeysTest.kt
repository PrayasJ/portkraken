package app.amphora.sdk

import app.amphora.sdk.internal.container.ownKeys
import org.junit.Assert.assertEquals
import org.junit.Test

class OwnKeysTest {
    @Test fun `only what games wrote is kept`() {
        val text = """
            WINE REGISTRY Version 2

            [Software\\Maker\\Game] 17
            #time=1d
            "a"=hex:01,\
              02

            [Software\\Microsoft\\Windows] 17
            "b"="c"

            [Software\\Wow6432Node\\GOG.com\\Games] 17
            "d"="e"

            [Software\\Wow6432Node\\Microsoft\\X] 17
            "f"="g"

            [System\\ControlSet001] 17
        """.trimIndent()
        assertEquals("\n[Software\\\\Maker\\\\Game] 17\n#time=1d\n\"a\"=hex:01,\\\n  02\n\n[Software\\\\Wow6432Node\\\\GOG.com\\\\Games] 17\n\"d\"=\"e\"\n", ownKeys(text))
    }

    @Test
    fun `only Wine's own blue desktop turns black`() {
        val head = "[Control Panel\\\\Colors] 17\n#time=1\n\"ActiveBorder\"=\"1 2 3\"\n"
        val rest = "\n\"ButtonFace\"=\"4 5 6\"\n\n[Other] 1\n\"Background\"=\"37 111 149\"\n"
        assertEquals("$head\"Background\"=\"0 0 0\"$rest", app.amphora.sdk.internal.container.blackDesktop("$head\"Background\"=\"37 111 149\"$rest"))
        val own = "$head\"Background\"=\"9 9 9\"$rest"
        assertEquals(own, app.amphora.sdk.internal.container.blackDesktop(own))
    }
}
