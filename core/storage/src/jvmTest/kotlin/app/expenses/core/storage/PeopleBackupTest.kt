package app.expenses.core.storage

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Release 0.21: a person's UPI ID and due day in backups. Optional keys, absent when there are none; restored only where the phone has none; a 0.20 reader drops them. Invented names. */
class PeopleBackupTest {
    private fun payloadText(d: Device) = BackupFile.encode(d.backup.export(), 1L).decodeToString()
    private fun roundTrip(d: Device): BackupData = BackupFile.decode(BackupFile.encode(d.backup.export(), 1L)).second

    private fun phone(node: String): Pair<Device, PeopleStore> = Device(node).let { it to PeopleStore(it.db) }

    @Test
    fun aBackupCarriesTheUpiIdAndDueDayAndAnEmptyPhoneRestoresThem() {
        val (a, pa) = phone("a")
        val priya = pa.create("Priya"); pa.create("Arjun")
        pa.setUpiId(priya.id, "priya@okaxis"); pa.setDueDay(priya.id, 20_830L)
        a.db.schemaQueries.putSetting("my_upi_id", "chandu@ybl"); a.db.schemaQueries.putSetting("notif_loans", "0")
        val text = payloadText(a)
        assertTrue("\"upi\":\"priya@okaxis\"" in text && "\"dueDay\":20830" in text, text)
        val (b, pb) = phone("b")
        b.backup.restore(roundTrip(a))
        assertEquals(pa.list(), pb.list())
        assertEquals("chandu@ybl", b.db.schemaQueries.settingValue("my_upi_id").executeAsOneOrNull())
        assertEquals("0", b.db.schemaQueries.settingValue("notif_loans").executeAsOneOrNull())
        assertEquals(a.backup.export(), b.backup.export())
    }

    @Test
    fun withoutThemTheFileHasNoSuchKeysSoA020LedgerIsBackedUpExactlyAsBefore() {
        val (a, pa) = phone("a")
        pa.create("Priya")
        val text = payloadText(a)
        assertFalse("\"upi\"" in text || "\"dueDay\"" in text, text)
        assertTrue("{\"id\":" in text && "\"name\":\"Priya\",\"deleted\":false}" in text, "the person is written exactly as 0.20 wrote it")
    }

    @Test
    fun aPersonAlreadyHereKeepsTheirOwnAndTakesOnlyWhatTheyLackAndBadValuesAreLeftOut() {
        val (a, pa) = phone("a")
        val priya = pa.create("Priya"); val arjun = pa.create("Arjun")
        pa.setUpiId(priya.id, "priya@okaxis"); pa.setDueDay(priya.id, 20_830L); pa.setUpiId(arjun.id, "arjun@ybl"); pa.setDueDay(arjun.id, 20_900L)
        val (b, pb) = phone("b")
        b.backup.restore(roundTrip(a)) // the same people (ids) on b
        pb.setUpiId(priya.id, "priya.new@okicici"); pb.setUpiId(arjun.id, null); pb.setDueDay(arjun.id, null)
        b.backup.restore(roundTrip(a))
        assertEquals("priya.new@okicici", pb.get(priya.id)!!.upiId, "her own UPI ID stays")
        assertEquals("arjun@ybl", pb.get(arjun.id)!!.upiId, "one with none takes the file's")
        assertEquals(20_900L, pb.get(arjun.id)!!.dueDay)
        val bad = roundTrip(a).let { d -> d.copy(people = d.people.map { it.copy(id = it.id + "x", upi = "not a upi id", dueDay = 999_999L) }) }
        val (c, pc) = phone("c")
        c.backup.restore(bad)
        assertTrue(pc.list().all { it.upiId == null && it.dueDay == null }, "people kept, bad values left out")
    }

    /** BackupPerson as 0.20.0 declared it, read the way every release reads a payload (unknown keys ignored). */
    @Serializable private data class Person020(val id: String, val name: String, val deleted: Boolean = false)
    @Serializable private data class Data020(val people: List<Person020> = emptyList())

    @Test
    fun the020ShapeReadsA021FileAndDropsTheNewKeys() {
        val (a, pa) = phone("a")
        val priya = pa.create("Priya"); pa.setUpiId(priya.id, "priya@okaxis"); pa.setDueDay(priya.id, 20_830L)
        val payload = payloadText(a).substringAfter('\n')
        val old = Json { ignoreUnknownKeys = true }.decodeFromString(Data020.serializer(), payload)
        assertEquals(listOf(Person020(priya.id, "Priya")), old.people)
    }
}
