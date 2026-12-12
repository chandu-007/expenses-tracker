package app.expenses.core.domain

/** The one line at the top of Your data that says how safe the data is: when the last backup was made and how much has been added since. No amounts are in it. */
object BackupStatus {
    const val NONE = "No backup yet"

    /**
     * The headline of Your data's backup card (Slice 153, board `Data`): "Last backup 3 days ago", "Last backup just now", or [NONE]. [lastAt] is when the last backup was made (epoch ms; null if never);
     * a time in the future (a clock put back) reads as just now.
     */
    fun headline(now: Long, lastAt: Long?): String = if (lastAt == null) NONE else "Last backup ${RelativeTime.ago(lastAt, now)}"

    /**
     * What changed since the last backup, under the headline: "12 entries added since", "1 entry added since", "Nothing new since". Null with no backup, or while [liveCount] (the entries now) is still
     * being counted. [countAtBackup] is how many entries the backup held.
     */
    fun since(lastAt: Long?, countAtBackup: Long, liveCount: Long?): String? {
        if (lastAt == null || liveCount == null) return null
        val added = liveCount - countAtBackup
        return when {
            added <= 0L -> "Nothing new since"
            added == 1L -> "1 entry added since"
            else -> "$added entries added since"
        }
    }
}
