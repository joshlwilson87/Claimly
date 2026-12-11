package au.org.claimly.data
import au.org.claimly.contracts.*
import java.io.*

/** Versioned snapshot format, independent of Android and Java object serialization. */
object LedgerCodec {
 private const val LIMIT = 1000000
 private fun DataOutputStream.str(v:String) { val b=v.toByteArray(Charsets.UTF_8); require(b.size<=LIMIT); writeInt(b.size); write(b) }
 private fun DataInputStream.str():String { val n=readInt(); require(n in 0..LIMIT); return ByteArray(n).also { readFully(it) }.toString(Charsets.UTF_8) }
 private fun DataOutputStream.opt(v:String?) { writeBoolean(v!=null); if(v!=null) str(v) }
 private fun DataInputStream.opt()=if(readBoolean()) str() else null
 private fun DataOutputStream.tax(v:Long?) { writeBoolean(v!=null); if(v!=null) writeLong(v) }
 private fun DataInputStream.tax()=if(readBoolean()) readLong() else null
 private fun <T> DataOutputStream.seq(v:Collection<T>, f:DataOutputStream.(T)->Unit) { require(v.size<=LIMIT); writeInt(v.size); v.forEach { f(it) } }
 private fun <T> DataInputStream.seq(f:DataInputStream.()->T):List<T> { val n=readInt(); require(n in 0..LIMIT); return List(n){f()} }
 fun encode(s:LedgerState):ByteArray { val bytes=ByteArrayOutputStream(); DataOutputStream(bytes).use { o -> with(o) {
 writeInt(0x434C4D59); writeInt(4)
 seq(s.invoices.values){str(it.id);str(it.document.id);str(it.merchant);str(it.date);writeLong(it.grossCents);tax(it.gstCents);opt(it.details.abn);opt(it.details.number);tax(it.details.subtotalCents);opt(it.details.paymentMethod)}
 seq(s.batches.values){ b -> str(b.id);str(b.kind.name);str(b.state.name);opt(b.name);seq(b.expenses){ e -> str(e.id);str(e.invoiceId);str(e.kind.name);str(e.date);str(e.description);writeLong(e.grossCents);tax(e.gstCents);opt(e.account);opt(e.businessPercent);seq(e.allocations){str(it.itemId);writeLong(it.grossCents);tax(it.gstCents)};seq(e.masks){writeInt(it.page);writeDouble(it.left);writeDouble(it.top);writeDouble(it.right);writeDouble(it.bottom)} } }
 seq(s.items){str(it.invoiceId);str(it.id);writeLong(it.gross);tax(it.gst);str(it.description);opt(it.quantity);opt(it.unitPrice);writeBoolean(it.adjustment)}
 seq(s.exports.entries){str(it.key);seq(it.value.workbooks){str(it.id)};seq(it.value.supportingPdfs){str(it.id)};opt(it.value.name)}
 seq(s.accounts){str(it)}
 } }; return bytes.toByteArray() }
 fun decode(bytes:ByteArray):LedgerState = DataInputStream(ByteArrayInputStream(bytes)).use { i -> with(i) {
 require(readInt()==0x434C4D59){"Unsupported ledger format"}
 val version=readInt(); require(version in 1..4){"Unsupported ledger format"}
 val invoices=seq{Invoice(str(),DocumentRef(str()),str(),str(),readLong(),tax(),if(version>=2) ReceiptDetails(opt(),opt(),tax(),opt()) else ReceiptDetails())}.associateBy{it.id}
 val batches=seq{val id=str(); val kind=BatchKind.valueOf(str()); val state=BatchState.valueOf(str()); val name=if(version>=4) opt() else null; Batch(id,kind,state,seq{Expense(str(),str(),ClaimKind.valueOf(str()),str(),str(),readLong(),tax(),opt(),opt(),seq{Allocation(str(),readLong(),tax())},seq{PageRect(readInt(),readDouble(),readDouble(),readDouble(),readDouble())})},name)}.associateBy{it.id}
 val items=seq{
    val base=InvoiceItem(str(),str(),readLong(),tax())
    if(version>=2) base.copy(description=str(),quantity=opt(),unitPrice=opt(),adjustment=readBoolean()) else base
 }
 val exports=seq{str() to ExportResult(seq{DocumentRef(str())},seq{DocumentRef(str())},if(version>=3) opt() else null)}.toMap()
 val accounts=seq{str()}.toSet(); require(read()==-1){"Trailing ledger data"}; LedgerState(invoices,if(version<4) batches.mapValues { (id,b) -> b.copy(name=exports[id]?.name) } else batches,items,exports,accounts)
 } }
}
