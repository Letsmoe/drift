package dev.letsmoe.drift.notifications

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPermissionTest {
    @Test
    fun androidBefore13NeedsNoPermission() {
        assertFalse(shouldAskForNotifications(sdkInt = 32, granted = false, alreadyAsked = false))
    }

    @Test
    fun androidFrom13AsksWhileItIsMissingAndWasNotAsked() {
        assertTrue(shouldAskForNotifications(sdkInt = 33, granted = false, alreadyAsked = false))
        assertTrue(shouldAskForNotifications(sdkInt = 36, granted = false, alreadyAsked = false))
    }

    @Test
    fun aGrantedPermissionIsNotAskedForAgain() {
        assertFalse(shouldAskForNotifications(sdkInt = 34, granted = true, alreadyAsked = false))
    }

    @Test
    fun aRefusalIsNotAskedForAgain() {
        assertFalse(shouldAskForNotifications(sdkInt = 34, granted = false, alreadyAsked = true))
    }
}
