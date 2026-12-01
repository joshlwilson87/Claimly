package au.org.claimly.data
import androidx.room.*
import java.util.concurrent.Callable

@Entity(tableName="ledger_snapshot")
data class LedgerRow(@PrimaryKey val id:Int=1, val payload:ByteArray)
@Dao interface LedgerDao {
 @Query("SELECT * FROM ledger_snapshot WHERE id = 1") fun load():LedgerRow?
 @Insert(onConflict=OnConflictStrategy.REPLACE) fun save(row:LedgerRow)
}
@Database(entities=[LedgerRow::class],version=1,exportSchema=true)
abstract class ClaimlyDatabase:RoomDatabase(){ abstract fun ledgerDao():LedgerDao }
/** Invoke from an IO dispatcher, never the Android main thread. */
class RoomLedger(private val db:ClaimlyDatabase, private val envelope:EncryptedEnvelope):LedgerStore {
 override fun read():LedgerState = db.ledgerDao().load()?.let{LedgerCodec.decode(envelope.open(it.payload,"room-ledger:v1"))} ?: LedgerState()
 override fun update(change:(LedgerState)->LedgerState):LedgerState = db.runInTransaction(Callable {
  val next=change(read()); db.ledgerDao().save(LedgerRow(payload=envelope.seal(LedgerCodec.encode(next),"room-ledger:v1"))); next
 })
}
