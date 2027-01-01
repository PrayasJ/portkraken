package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.SteamInstallScript
import kotlin.test.Test
import kotlin.test.assertEquals

class SteamInstallScriptTest {
    private val script = """
        "InstallScript"
        {
            "Registry"
            {
                // a note
                "HKEY_LOCAL_MACHINE\\SOFTWARE\\Maker\\Game"
                {
                    "string"
                    {
                        "InstallDir" "%INSTALLDIR%\\data"
                        "Other" "%APPDATA%"
                        "english" { "Language" "English" }
                        "german" { "Language" "Deutsch" }
                    }
                    "dword" { "Version" "3" }
                }
            }
            "Run Process" { "x" { "process 1" "%INSTALLDIR%\\setup.exe" } }
        }
    """

    @Test fun `reads the registry entries in both of Windows' views`() {
        val found = SteamInstallScript.registry(script)
        val wanted = mapOf("InstallDir" to "\${install}\\data", "Language" to "English", "Version" to "dword:00000003")
        assertEquals(wanted, found["HKLM\\SOFTWARE\\Maker\\Game"])
        assertEquals(wanted, found["HKLM\\Software\\Wow6432Node\\Maker\\Game"])
        assertEquals(2, found.size)
    }

    @Test fun `anything else is left alone`() {
        assertEquals(emptyMap(), SteamInstallScript.registry("\"AppState\" { \"appid\" \"1\" }"))
        assertEquals(emptyMap(), SteamInstallScript.registry("\"InstallScript\" { \"Registry\" { \"HKEY_CLASSES_ROOT\\\\x\" { \"string\" { \"a\" \"b\" } } } }"))
        assertEquals(emptyMap(), SteamInstallScript.registry("{{{\""))
    }
}
