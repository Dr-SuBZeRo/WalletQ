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
        assertTrue(manager.loadDemoProfile("demo-alex-personal").isFailure)
        assertTrue(manager.resetDemoProfile("demo-alex-personal").isFailure)
        assertTrue(manager.switchToDemoProfile("demo-alex-personal").isFailure)
    }

    @Test
    fun debugDemoClasses_areAbsentFromReleaseClasspath() {
        val debugClasses = listOf(
            "com.walletq.core.demo.DebugDemoDataManager",
            "com.walletq.core.demo.DebugDemoDataManager\$TxBuilder",
            "com.walletq.feature.more.DemoDataViewModel"
        )
        for (className in debugClasses) {
            val present = try {
                Class.forName(className)
                true
            } catch (_: ClassNotFoundException) {
                false
            }
            assertFalse("$className must not be packaged in release builds", present)
        }
    }
}
