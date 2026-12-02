package com.example.data

import android.content.Context
import android.content.SharedPreferences

/**
 * Snapshot of persisted player progress stored across app restarts.
 */
data class PlayerProgress(
    val currentLevel: Int = 1,
    val hearts: Int = 3,
    val hints: Int = 3,
    val completedLevels: Set<Int> = emptySet(),
    val isMuted: Boolean = false
)

/**
 * Lightweight SharedPreferences-backed persistence for player progress.
 * Automatically resumes from the last unlocked level on launch and only resets
 * when [reset] is explicitly invoked via the "Reset progress" button.
 */
class ProgressRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): PlayerProgress {
        val currentLevel = prefs.getInt(KEY_CURRENT_LEVEL, 1).coerceAtLeast(1)
        val hearts = prefs.getInt(KEY_HEARTS, DEFAULT_HEARTS).coerceIn(0, DEFAULT_HEARTS)
        val hints = prefs.getInt(KEY_HINTS, DEFAULT_HINTS).coerceAtLeast(0)
        val isMuted = prefs.getBoolean(KEY_IS_MUTED, false)
        val completedStrings = prefs.getStringSet(KEY_COMPLETED_LEVELS, emptySet()).orEmpty()
        val completedLevels = completedStrings.mapNotNull { it.toIntOrNull() }.toSet()

        return PlayerProgress(
            currentLevel = currentLevel,
            hearts = hearts,
            hints = hints,
            completedLevels = completedLevels,
            isMuted = isMuted
        )
    }

    fun save(progress: PlayerProgress) {
        prefs.edit()
            .putInt(KEY_CURRENT_LEVEL, progress.currentLevel.coerceAtLeast(1))
            .putInt(KEY_HEARTS, progress.hearts.coerceIn(0, DEFAULT_HEARTS))
            .putInt(KEY_HINTS, progress.hints.coerceAtLeast(0))
            .putBoolean(KEY_IS_MUTED, progress.isMuted)
            .putStringSet(
                KEY_COMPLETED_LEVELS,
                progress.completedLevels.map { it.toString() }.toSet()
            )
            .apply()
    }

    fun reset(preserveMute: Boolean = true): PlayerProgress {
        val muted = if (preserveMute) prefs.getBoolean(KEY_IS_MUTED, false) else false
        val fresh = PlayerProgress(
            currentLevel = 1,
            hearts = DEFAULT_HEARTS,
            hints = DEFAULT_HINTS,
            completedLevels = emptySet(),
            isMuted = muted
        )
        save(fresh)
        return fresh
    }

    companion object {
        private const val PREFS_NAME = "game_player_progress_v1"
        private const val KEY_CURRENT_LEVEL = "current_level"
        private const val KEY_HEARTS = "hearts"
        private const val KEY_HINTS = "hints"
        private const val KEY_COMPLETED_LEVELS = "completed_levels"
        private const val KEY_IS_MUTED = "is_muted"
        const val DEFAULT_HEARTS = 3
        const val DEFAULT_HINTS = 3
    }
}
