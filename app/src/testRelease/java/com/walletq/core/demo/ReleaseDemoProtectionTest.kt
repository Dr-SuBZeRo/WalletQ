package com.walletq.core.demo

import com.walletq.core.demo.NoOpDemoDataManager
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseDemoProtectionTest {

    @Test
    fun noOpDemoDataManager_disablesDemoModeAndRejectsOperations() = runTest {
        val manager = NoOpDemoDataManager()
        assertFalse(manager.isDemoModeAvailable)
        assertFalse(manager.getStatus().isAvailable)
        assertTrue(manager.loadDemoData().isFailure)
        assertTrue(manager.resetDemoData().isFailure)
        assertTrue(manager.removeDemoData().isFailure)
    }

    @Test
    fun debugDemoDataManagerClass_isAbsentFromReleaseClasspath() {
        val present = try {
            Class.forName("com.walletq.core.demo.DebugDemoDataManager")
            true
        } catch (_: ClassNotFoundException) {
            false
        }
        assertFalse("DebugDemoDataManager must not be packaged in release builds", present)
    }
}
