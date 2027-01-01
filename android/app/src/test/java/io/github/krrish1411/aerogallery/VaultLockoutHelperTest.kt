package io.github.krrish1411.aerogallery

import io.github.krrish1411.aerogallery.ui.vault.VaultLockoutHelper
import org.junit.Assert.assertEquals
import org.junit.Test

class VaultLockoutHelperTest {

    @Test
    fun exponentialLockoutScheduleMatchesSpec() {
        assertEquals(0L, VaultLockoutHelper.penaltyMsForAttempts(0))
        assertEquals(0L, VaultLockoutHelper.penaltyMsForAttempts(4))
        assertEquals(15_000L, VaultLockoutHelper.penaltyMsForAttempts(5))
        assertEquals(60_000L, VaultLockoutHelper.penaltyMsForAttempts(6))
        assertEquals(300_000L, VaultLockoutHelper.penaltyMsForAttempts(7))
        assertEquals(300_000L, VaultLockoutHelper.penaltyMsForAttempts(8))
        assertEquals(900_000L, VaultLockoutHelper.penaltyMsForAttempts(9))
        assertEquals(900_000L, VaultLockoutHelper.penaltyMsForAttempts(12))
    }
}
