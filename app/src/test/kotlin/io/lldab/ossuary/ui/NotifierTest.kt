package io.lldab.ossuary.ui

import androidx.compose.material3.SnackbarHostState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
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

    @Test fun doneSaysAPlainMessageWithoutUndoOnlyWhenTheActionDidSomething() = runTest {
        val host = SnackbarHostState()
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val n = Notifier(host, scope)
        var acts = 0
        n.done("Removed") { acts++; false }
        assertNull(host.currentSnackbarData)
        n.done("Removed") { acts++; true }
        assertEquals(2, acts)
        assertEquals("Removed", host.currentSnackbarData!!.visuals.message)
        assertNull(host.currentSnackbarData!!.visuals.actionLabel)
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

    private fun TestScope.fixture(): Triple<SnackbarHostState, CoroutineScope, CoroutineScope> =
        Triple(SnackbarHostState(), CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job()),
            CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job()))

    @Test fun deferredUndoCommitsNothing() = runTest {
        val (host, ui, app) = fixture()
        var commits = 0
        val n = Notifier(host, ui, app)
        n.deferred("L1", "Closing Lot") { commits++ }
        assertTrue(n.isPending("L1"))
        host.currentSnackbarData!!.performAction()
        assertEquals(0, commits)
        assertFalse(n.isPending("L1"))
    }

    @Test fun plainMessagesWaitForAPendingClose() = runTest {
        val (host, ui, app) = fixture()
        val n = Notifier(host, ui, app)
        n.deferred("L1", "Closing Lot") { }
        n.sayUnlessPending("Added")
        assertEquals("Closing Lot", host.currentSnackbarData!!.visuals.message)
        host.currentSnackbarData!!.performAction()
        n.sayUnlessPending("Added")
        assertEquals("Added", host.currentSnackbarData!!.visuals.message)
    }

    @Test fun deferredTimeoutOrReplacedCommitsOnce() = runTest {
        val (host, ui, app) = fixture()
        var a = 0
        var b = 0
        val n = Notifier(host, ui, app)
        n.deferred("L1", "one") { a++ }
        host.currentSnackbarData!!.dismiss()
        assertEquals(1, a)
        n.deferred("L2", "two") { b++ }
        n.say("replaced")
        assertEquals(1, b)
        assertFalse(n.isPending("L2"))
    }

    @Test fun deferredSurvivesTheUiScopeBeingCancelled() = runTest {
        val (host, ui, app) = fixture()
        var commits = 0
        val n = Notifier(host, ui, app)
        n.deferred("L1", "Closing") { commits++ }
        ui.cancel()
        assertEquals(1, commits)
        assertFalse(n.isPending("L1"))
    }

    @Test fun aSecondDeferredWithTheSameKeyWhilePendingIsIgnored() = runTest {
        val (host, ui, app) = fixture()
        var commits = 0
        val n = Notifier(host, ui, app)
        n.deferred("L1", "first") { commits++ }
        n.deferred("L1", "second") { commits += 10 }
        assertEquals("first", host.currentSnackbarData!!.visuals.message)
        host.currentSnackbarData!!.dismiss()
        assertEquals(1, commits)
    }
}
