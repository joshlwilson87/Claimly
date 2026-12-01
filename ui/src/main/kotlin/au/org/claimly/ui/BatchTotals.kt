package au.org.claimly.ui
import au.org.claimly.contracts.*
internal data class BatchTotals(val gross:Long,val knownGst:Long,val unknownGstCount:Int,val vehicleCount:Int)
internal fun summarizeBatch(batch:Batch):BatchTotals = BatchTotals(
    batch.expenses.sumOf { it.grossCents }, batch.expenses.sumOf { it.gstCents ?: 0L },
    batch.expenses.count { it.gstCents==null }, batch.expenses.count { it.kind==ClaimKind.VEHICLE }
)
