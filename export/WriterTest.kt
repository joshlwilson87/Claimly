package au.org.claimly.export
import au.org.claimly.contracts.*
import java.io.File
fun main(args:Array<String>) {
    for((i,kind) in listOf(BatchKind.MDBA,BatchKind.REIMBURSEMENT).withIndex()) {
        val e=Expense("e","i",if(i==0) ClaimKind.VEHICLE else ClaimKind.REIMBURSEMENT,"2026-11-01","=1+1",11000,1000,if(i==1) "General" else null,"66.13")
        val p=ExportPlanner.plan(Batch("b",kind,BatchState.DRAFT,listOf(e))).single()
        val source=File(args[i]); val before=source.readBytes()
        val bytes=source.inputStream().use { XlsxWriter.write(it,kind,p) }
        check(source.readBytes().contentEquals(before))
        check(runCatching { source.inputStream().use { XlsxWriter.write(it,kind,p.copy(cells=mapOf("Z999" to CellValue.Text("bad")))) } }.isFailure)
        File(args[2],"test$i.xlsx").writeBytes(bytes)
    }
    println("4 writer checks passed; two workbooks generated")
}
