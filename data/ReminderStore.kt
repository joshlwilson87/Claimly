package au.org.claimly.data
import au.org.claimly.core.ExpenseReminder
import java.io.*
import java.time.LocalDate

class ReminderStore(private val file: File, private val envelope: EncryptedEnvelope) {
    @Synchronized fun read(): List<ExpenseReminder> = if (!file.exists()) emptyList() else decode(envelope.read(file,"reminders:v1"))
    @Synchronized fun update(change: (List<ExpenseReminder>) -> List<ExpenseReminder>): List<ExpenseReminder> {
        val next = change(read()); envelope.write(file,encode(next),"reminders:v1"); return next
    }
    companion object {
        fun encode(rows: List<ExpenseReminder>): ByteArray {
            require(rows.size <= 1000 && rows.map { it.id }.distinct().size == rows.size)
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use { out ->
                out.writeInt(1); out.writeInt(rows.size)
                rows.forEach { r ->
                    require(r.id.length <= 128 && r.label.length <= 512)
                    out.writeUTF(r.id); out.writeUTF(r.label); out.writeLong(r.anchor.toEpochDay()); out.writeInt(r.everyMonths); out.writeBoolean(r.enabled)
                    out.writeBoolean(r.acknowledgedThrough != null); r.acknowledgedThrough?.let { out.writeLong(it.toEpochDay()) }
                }
            }; return bytes.toByteArray()
        }
        fun decode(bytes: ByteArray): List<ExpenseReminder> = DataInputStream(bytes.inputStream()).use { input ->
            require(input.readInt() == 1); val count = input.readInt(); require(count in 0..1000)
            val rows = List(count) { ExpenseReminder(input.readUTF(),input.readUTF(),LocalDate.ofEpochDay(input.readLong()),input.readInt(),input.readBoolean(),if(input.readBoolean()) LocalDate.ofEpochDay(input.readLong()) else null) }
            require(input.read() == -1); encode(rows); rows
        }
    }
}
