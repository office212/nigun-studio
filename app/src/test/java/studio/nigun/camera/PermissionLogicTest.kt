package studio.nigun.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionLogicTest {
    private fun d(granted: Boolean = false, asked: Boolean = true, requesting: Boolean = false, rationale: Boolean = false,
                  denials: Int = 0, instant: Boolean = false) = PermissionLogic.decide(granted, asked, requesting, rationale, denials, instant)

    @Test fun everyPath() {
        assertEquals("first run asks by itself", PermUi.AUTO_ASK, d(asked = false))
        assertEquals("dialog up", PermUi.WAITING, d(requesting = true))
        assertEquals("granted (also 'only this time')", PermUi.GRANTED, d(granted = true, denials = 5, instant = true))
        assertEquals("denied once: Android shows the rationale", PermUi.ASK_BUTTON, d(rationale = true, denials = 1))
        assertEquals("dismissed without answering", PermUi.ASK_BUTTON, d(denials = 0))
        assertEquals("denied twice: don't ask again", PermUi.SETTINGS, d(denials = 2))
        assertEquals("request came back instantly: blocked", PermUi.SETTINGS, d(denials = 1, instant = true))
        assertEquals("one-time grant expired", PermUi.ASK_BUTTON, d(denials = 0))
    }

    @Test fun resultBookkeeping() {
        assertEquals(1, PermissionLogic.afterResult(false, 0))
        assertEquals(0, PermissionLogic.afterResult(true, 3))
        assertTrue(PermissionLogic.deniedInstantly(false, 80))
        assertTrue(!PermissionLogic.deniedInstantly(false, 2_000))
        assertTrue(!PermissionLogic.deniedInstantly(true, 10))
        assertEquals(PermState.DENIED_BLOCKED, PermissionLogic.state(PermUi.SETTINGS))
    }

    /**
     * Simulates Android 11+ (One UI): after two denials the system stops showing the dialog and answers "denied"
     * at once. A person who keeps pressing the main button and always declines must end on SETTINGS, see the
     * dialog at most twice, and the app must ask by itself only once: never stuck, never looping.
     */
    @Test fun neverLoopsAndNeverSticks() {
        var asked = false; var denials = 0; var instant = false; var systemDenials = 0
        var dialogsShown = 0; var autoAsks = 0
        var ui = PermissionLogic.decide(false, asked, false, false, denials, instant)
        repeat(10) {
            when (ui) {
                PermUi.AUTO_ASK, PermUi.ASK_BUTTON -> {
                    if (ui == PermUi.AUTO_ASK) autoAsks++
                    asked = true
                    val showsDialog = systemDenials < 2
                    if (showsDialog) { dialogsShown++; systemDenials++ }
                    denials = PermissionLogic.afterResult(false, denials)
                    instant = PermissionLogic.deniedInstantly(false, if (showsDialog) 1_500 else 40)
                }
                else -> {}
            }
            val rationale = systemDenials == 1
            ui = PermissionLogic.decide(false, asked, false, rationale, denials, instant)
        }
        assertEquals(PermUi.SETTINGS, ui)
        assertEquals(1, autoAsks)
        assertTrue(dialogsShown <= 2)
        // granting in the settings and coming back opens the camera
        assertEquals(PermUi.GRANTED, PermissionLogic.decide(true, asked, false, false, denials, instant))
    }
}
