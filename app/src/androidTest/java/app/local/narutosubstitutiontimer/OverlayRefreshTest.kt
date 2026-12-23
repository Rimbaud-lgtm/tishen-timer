package app.local.narutosubstitutiontimer

import androidx.test.platform.app.InstrumentationRegistry
import app.local.narutosubstitutiontimer.overlay.CountdownOverlay
import org.junit.Test

class OverlayRefreshTest {
    /** Android 11 used to stop the app here after a few rotations. */
    @Test fun canBeRebuiltManyTimes() {
        val test = InstrumentationRegistry.getInstrumentation()
        test.runOnMainSync {
            val overlay = CountdownOverlay(test.targetContext, Settings(test.targetContext), {}, {})
            repeat(30) {
                overlay.settingsChanged()
                overlay.refreshIfNeeded()
            }
            overlay.hide()
        }
    }
}
