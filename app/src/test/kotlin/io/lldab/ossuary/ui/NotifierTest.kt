package io.lldab.ossuary.ui

import androidx.compose.material3.SnackbarHostState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotifierTest {
    @Test fun theActionRunsThenUndoRunsOnATapInTheNotifiersOwnScope() = runTest {
        val host = SnackbarHostState()
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job())
        // a screen's scope, cancelled the moment its screen is gone: it must change nothing
        val screen = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val log = mutableListOf<String>()
        screen.cancel()
        Notifier(host, scope).undoable("Trade deleted", act = { log += "act"; true }) { log += "undo" }
        assertEquals(listOf("act"), log)
        assertEquals("Trade deleted", host.currentSnackbarData!!.visuals.message)
        assertEquals("Undo", host.currentSnackbarData!!.visuals.actionLabel)
        host.currentSnackbarData!!.performAction()
        assertEquals(listOf("act", "undo"), log)
        scope.cancel()
    }

    @Test fun anActionThatDidNothingShowsNoSnackbar() = runTest {
        val host = SnackbarHostState()
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job())
        var undone = false
        Notifier(host, scope).undoable("Trade completed", act = { false }) { undone = true }
        assertNull(host.currentSnackbarData)
        assertFalse(undone)
        scope.cancel()
    }

    @Test fun dismissingDoesNotUndoAndANewOneReplacesTheOld() = runTest {
        val host = SnackbarHostState()
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job())
        var undone = 0
        val n = Notifier(host, scope)
        n.undoable("one") { undone++ }
        host.currentSnackbarData!!.dismiss()
        assertEquals(0, undone)
        assertNull(host.currentSnackbarData)
        n.undoable("two") { undone += 10 }
        assertNotNull(host.currentSnackbarData)
        assertTrue(host.currentSnackbarData!!.visuals.message == "two")
        scope.cancel()
    }
}
