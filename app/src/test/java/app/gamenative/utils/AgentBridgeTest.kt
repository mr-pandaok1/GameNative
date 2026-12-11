package app.gamenative.utils

import com.winlator.container.ContainerData
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AgentBridgeTest {
    @Test fun applyPendingJsonUpdatesContainerFieldsAndPreservesHtml5Variant() {
        val initial = ContainerData(
            name = "Night",
            screenSize = "1280x720",
            executablePath = "NightofRevenge.exe",
            dxwrapper = "dxvk",
            containerVariant = "bionic",
            loadMods = false,
        )
        val pending = JSONObject(
            """
            {
              "executablePath": "C:\\NightofRevenge_1.07good\\NightofRevenge.exe",
              "execArgs": "-force-d3d11",
              "loadMods": true,
              "containerVariant": "html5"
            }
            """.trimIndent(),
        )
        val updated = AgentBridge.applyPendingJsonToData(initial, pending)
        assertEquals("C:\\NightofRevenge_1.07good\\NightofRevenge.exe", updated.executablePath)
        assertEquals("-force-d3d11", updated.execArgs)
        assertTrue(updated.loadMods)
        assertEquals("bionic", updated.containerVariant)
    }
}
