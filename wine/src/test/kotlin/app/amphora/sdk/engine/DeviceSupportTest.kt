package app.amphora.sdk.engine

import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceSupportTest {
    private fun support(adreno: Int) =
        DeviceInfo("", "", null, "Adreno (TM) $adreno", adreno, "", 31, "", 4096, 0, 0, 0, listOf("arm64-v8a")).support

    @Test fun `old chips are let in as untried and older ones are not`() {
        assertTrue(support(610) is Support.Untested)
        assertTrue(support(650) is Support.Untested)
        assertTrue(support(740) is Support.Supported)
        assertTrue(support(540) is Support.Unsupported)
    }
}
