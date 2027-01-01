package app.amphora.sdk.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceSupportTest {
    private fun device(gpu: String?, adreno: Int? = null) =
        DeviceInfo("", "", null, gpu, adreno, "", 31, "", 4096, 0, 0, 0, listOf("arm64-v8a"))

    @Test fun `old chips are let in as untried`() {
        for (chip in listOf(610, 650)) assertTrue(device("Adreno (TM) $chip", chip).support is Support.Untested)
        assertTrue(device("Adreno (TM) 740", 740).support is Support.Supported)
        assertFalse(device("Adreno (TM) 610", 610).systemDriver)
    }

    @Test fun `others run on their own driver`() {
        for (chip in listOf(device("Adreno (TM) 540", 540), device("Mali-G78"), device("Samsung Xclipse 940"))) {
            assertTrue(chip.support is Support.Untested)
            assertTrue(chip.systemDriver)
        }
        assertTrue(device("Mali-G78").plainDirect3d)
        assertTrue(device("Mali-G78").lacksPcTextures)
        assertFalse(device("Adreno (TM) 540", 540).lacksPcTextures)
        assertFalse(device("Samsung Xclipse 940").plainDirect3d)
        assertTrue(device(null).support is Support.Unsupported)
    }
}
