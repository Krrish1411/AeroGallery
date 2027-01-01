package io.github.krrish1411.aerogallery.ui.vault

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/**
 * Shared monotonic exponential lockout helper for both VaultGateScreen and VaultSettingsSheet.
 * Clears `lockout_duration_ms` once a lockout expires so later reboots never re-arm a stale penalty.
 */
object VaultLockoutHelper {

    private const val PREFS = "aero_vault_lockout"
    private const val KEY_ATTEMPTS = "failed_attempts"
    private const val KEY_UNTIL = "lockout_until_elapsed_ms"
    private const val KEY_DURATION = "lockout_duration_ms"
    private const val KEY_BOOT = "boot_count"

    fun penaltyMsForAttempts(attempts: Int): Long = when {
        attempts >= 9 -> 900_000L
        attempts >= 7 -> 300_000L
        attempts >= 6 -> 60_000L
        attempts >= 5 -> 15_000L
        else -> 0L
    }

    fun remainingLockoutSec(context: Context): Long {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = SystemClock.elapsedRealtime()
        val storedBoot = prefs.getInt(KEY_BOOT, -1)
        val curBoot = currentBootCount(context)
        val duration = prefs.getLong(KEY_DURATION, 0L)
        if (storedBoot != -1 && curBoot != -1 && storedBoot != curBoot && duration > 0L) {
            prefs.edit()
                .putInt(KEY_BOOT, curBoot)
                .putLong(KEY_UNTIL, now + duration)
                .apply()
            return (duration / 1000L).coerceAtLeast(1L)
        }
        val until = prefs.getLong(KEY_UNTIL, 0L)
        if (until <= 0L) return 0L
        if (now >= until) {
            prefs.edit().putLong(KEY_UNTIL, 0L).putLong(KEY_DURATION, 0L).apply()
            return 0L
        }
        return ((until - now) / 1000L).coerceAtLeast(1L)
    }

    fun recordFailure(context: Context): Long {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = SystemClock.elapsedRealtime()
        val attempts = prefs.getInt(KEY_ATTEMPTS, 0) + 1
        val penaltyMs = penaltyMsForAttempts(attempts)
        prefs.edit()
            .putInt(KEY_ATTEMPTS, attempts)
            .putInt(KEY_BOOT, currentBootCount(context))
            .putLong(KEY_DURATION, penaltyMs)
            .putLong(KEY_UNTIL, if (penaltyMs > 0L) now + penaltyMs else 0L)
            .apply()
        return penaltyMs
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_ATTEMPTS, 0)
            .putLong(KEY_UNTIL, 0L)
            .putLong(KEY_DURATION, 0L)
            .apply()
    }

    private fun currentBootCount(context: Context): Int =
        runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1) }.getOrDefault(-1)
}
