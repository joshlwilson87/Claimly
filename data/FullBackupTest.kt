package au.org.claimly.data
import au.org.claimly.contracts.*
import java.util.UUID
fun main() {
 val id=UUID.randomUUID().toString(); val invoice=Invoice("i",DocumentRef(id),"Test","2026-01-01",100,0)
 val s=FullSnapshot(LedgerState(invoices=mapOf("i" to invoice)),mapOf(id to byteArrayOf(1,2,3)),byteArrayOf(4),byteArrayOf(5),mapOf(BatchKind.MDBA to byteArrayOf(6,7)))
 val pw="synthetic-password".toCharArray(); val b=FullBackup.encode(s,pw); val r=FullBackup.decode(b,pw)
 check(r.ledger==s.ledger); check(r.documents.getValue(id).contentEquals(s.documents.getValue(id))); check(r.settings.contentEquals(s.settings)&&r.reminders.contentEquals(s.reminders))
 check(r.templates.getValue(BatchKind.MDBA).contentEquals(s.templates.getValue(BatchKind.MDBA)))
 check(runCatching { FullBackup.decode(b,"incorrect-password".toCharArray()) }.isFailure)
 check(runCatching { FullBackup.encode(s.copy(documents=emptyMap()),pw) }.isFailure)
 b[b.lastIndex]=(b.last().toInt() xor 1).toByte(); check(runCatching { FullBackup.decode(b,pw) }.isFailure)
 println("7 full backup checks passed")
}
