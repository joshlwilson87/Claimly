package au.org.claimly.ui
import au.org.claimly.contracts.*
internal fun invoiceIssues(merchant:String,date:String,gross:String,gst:String):List<String> = buildList {
    val g=cents(gross); val t=cents(gst)
    if(merchant.isBlank()) add("Enter a merchant.")
    if(!validDate(date)) add("Enter a valid date (YYYY-MM-DD).")
    if(g==null) add("Enter a valid total with up to two decimal places.")
    if(gst.isNotBlank() && (t==null || g==null || t>g)) add("GST must be between zero and the total, or blank if unknown.")
}
internal fun expenseIssues(invoice:Invoice, remaining:Long, batch:Batch?, kind:ClaimKind, description:String,gross:String,gst:String,account:String?,accounts:List<String>,percent:String):List<String> = buildList {
    val g=cents(gross); val t=cents(gst); val p=percent.toBigDecimalOrNull()
    if(batch==null || batch.state!=BatchState.DRAFT) add("Select a draft batch.")
    else if((batch.kind==BatchKind.REIMBURSEMENT)!=(kind==ClaimKind.REIMBURSEMENT)) add("Select a compatible claim category.")
    if(description.isBlank()) add("Enter a description.")
    if(g==null || g<=0 || g>remaining) add("Enter a positive amount no greater than the remaining invoice balance.")
    if(gst.isNotBlank() && (t==null || g==null || t>g)) add("GST must be between zero and the allocated amount, or blank.")
    if(kind==ClaimKind.VEHICLE && (g!=invoice.grossCents || p==null || p.signum()<0 || p>java.math.BigDecimal(100))) add("Vehicle claims require the full invoice and a business percentage from 0 to 100.")
    if(kind==ClaimKind.REIMBURSEMENT && account !in accounts) add("Select a reimbursement account.")
}
