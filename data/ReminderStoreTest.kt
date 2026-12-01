package au.org.claimly.data
import au.org.claimly.core.ExpenseReminder
import java.time.LocalDate
import javax.crypto.KeyGenerator
import java.nio.file.Files
fun main() {
 val dir=Files.createTempDirectory("reminder-test").toFile()
 try {
 val key=KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
 val store=ReminderStore(dir.resolve("reminders.enc"),EncryptedEnvelope(key))
 val r=ExpenseReminder("a","Subscription",LocalDate.of(2026,1,31),1)
 check(store.read().isEmpty()); store.update { listOf(r) }; check(store.read()==listOf(r))
 store.update { it.map { row -> row.acknowledge(r.anchor) } }; check(store.read().single().nextDue()==LocalDate.of(2026,2,28))
 check(runCatching { store.update { it+it } }.isFailure); check(store.read().size==1)
 check(runCatching { ReminderStore.decode(ReminderStore.encode(listOf(r))+byteArrayOf(0)) }.isFailure)
 println("6 reminder checks passed")
 } finally { dir.deleteRecursively() }
}
