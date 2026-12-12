package app.expenses.core.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class BackupStatusTest {
    private val day = 86_400_000L
    private val now = 1_000 * day

    @Test
    fun withNoBackupItSaysSo() {
        assertEquals("No backup yet", BackupStatus.headline(now, null))
        assertNull(BackupStatus.since(null, 0, 40))
    }

    @Test
    fun aBackupSaysWhenAndHowManyEntriesWereAddedSince() {
        assertEquals("Last backup 3 days ago", BackupStatus.headline(now, now - 3 * day))
        assertEquals("12 entries added since", BackupStatus.since(now - 3 * day, 100, 112))
        assertEquals("Last backup yesterday", BackupStatus.headline(now, now - day - 1))
        assertEquals("1 entry added since", BackupStatus.since(now - day - 1, 100, 101))
    }

    @Test
    fun nothingAddedOrSomeDeletedSaysNothingNew() {
        assertEquals("Last backup just now", BackupStatus.headline(now, now - 5_000))
        assertEquals("Nothing new since", BackupStatus.since(now - 5_000, 7, 7))
        assertEquals("Nothing new since", BackupStatus.since(now - 2 * day, 50, 45))
    }

    @Test
    fun whileTheEntriesAreStillBeingCountedItSaysOnlyWhen() {
        assertEquals("Last backup 3 days ago", BackupStatus.headline(now, now - 3 * day))
        assertNull(BackupStatus.since(now - 3 * day, 100, null))
    }

    @Test
    fun aClockThatWentBackwardsReadsAsJustNow() {
        assertEquals("Last backup just now", BackupStatus.headline(now, now + day))
    }

    @Test
    fun theLinesNeverCarryAnAmountOrAWarningWord() {
        for (t in listOf(BackupStatus.headline(now, now - 40 * day), BackupStatus.since(now - 40 * day, 10, 500)!!)) {
            assertFalse(t.contains("\u20B9") || t.contains("!") || t.contains("overdue", ignoreCase = true) || t.contains("warning", ignoreCase = true), t)
        }
    }

    /** Slice 153 (decision 15): Your data's chip follows More's reminder rule, without its snooze; no chip before the first backup unless one is due. */
    @Test
    fun theChipIsDueByMoresRuleAndSafeOtherwise() {
        assertEquals("Due", BackupNudge.chip(BackupNudge.FIRST_BACKUP_ENTRIES, null, now))
        assertNull(BackupNudge.chip(3, null, now))
        assertEquals("Safe", BackupNudge.chip(500, LastBackup(now - 3 * day, 490), now))
        assertEquals("Due", BackupNudge.chip(500, LastBackup(now - 40 * day, 400), now))
        assertEquals("Safe", BackupNudge.chip(500, LastBackup(now - 40 * day, 495), now), "old, but little was added since")
    }
}
