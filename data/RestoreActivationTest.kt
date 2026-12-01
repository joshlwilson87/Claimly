package au.org.claimly.data
fun main() {
    val pw = "synthetic-password".toCharArray()
    val snapshot = FullSnapshot(LedgerState(), emptyMap(), byteArrayOf(1), byteArrayOf())
    val backup = FullBackup.encode(snapshot,pw)
    var staged = 0; var closed = 0; var published = 0; var fail = true
    val target = object : RestoreTarget {
        override fun stage(snapshot: FullSnapshot): StagedRestore {
            staged++
            return object : StagedRestore {
                override fun publish() { check(!fail); published++ }
                override fun close() { closed++ }
            }
        }
    }
    val activation = RestoreActivation(target)
    check(runCatching { activation.activate(backup,"incorrect-password".toCharArray()) }.isFailure)
    check(staged == 0)
    check(runCatching { activation.activate(backup,pw) }.isFailure)
    check(closed == 1 && published == 0)
    fail = false; activation.activate(backup,pw)
    check(staged == 2 && closed == 2 && published == 1)
    println("5 activation checks passed")
}
