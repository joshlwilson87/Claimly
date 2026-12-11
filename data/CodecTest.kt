package au.org.claimly.data
import au.org.claimly.contracts.*
fun main(){
 val i=Invoice("i",DocumentRef("d"),"Café", "2026-11-01",1000,90)
 val e=Expense("e","i",ClaimKind.EMPLOYMENT,i.date,"Test",400,40,null,null,listOf(Allocation("a",400,40)),listOf(PageRect(0,.1,.2,.3,.4)))
 val s=LedgerState(mapOf(i.id to i),mapOf("b" to Batch("b",BatchKind.MDBA,BatchState.EXPORTED,listOf(e),"Josh MDBA December 2026")),listOf(InvoiceItem("i","a",500,45)),mapOf("b" to ExportResult(listOf(DocumentRef("w")),listOf(DocumentRef("p")), "Josh MDBA December 2026")))
 val bytes=LedgerCodec.encode(s)
 check(LedgerCodec.decode(bytes)==s)
 check(LedgerCodec.decode(LedgerCodec.encode(LedgerState()))==LedgerState())
 check(runCatching{LedgerCodec.decode(bytes.copyOf(bytes.size-1))}.isFailure)
 check(runCatching{LedgerCodec.decode(bytes+byteArrayOf(0))}.isFailure)
 check(runCatching{LedgerCodec.decode(bytes.clone().also{it[7]=127})}.isFailure)
 check(ExportNames.workbook("Josh MDBA December 2026",0,1)=="Josh MDBA December 2026.xlsx")
 check(ExportNames.pdf("Josh MDBA December 2026",1,2)=="Josh MDBA December 2026 - Receipts - Part 2.pdf")
 check(!ExportNames.stem("../unsafe/name").contains('/'))
 println("8 codec and naming checks passed")
}
