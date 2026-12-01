package au.org.claimly.data
fun main() {
 val p="a strong test password".toCharArray(); val state=LedgerState(accounts=setOf("Test")); val b=PortableBackup.encode(state,p)
 check(PortableBackup.decode(b,p)==state)
 check(!b.contentEquals(PortableBackup.encode(state,p)))
 check(runCatching{PortableBackup.decode(b,"wrong test password".toCharArray())}.isFailure)
 check(runCatching{PortableBackup.decode(b.clone().apply{this[lastIndex]=(this[lastIndex].toInt() xor 1).toByte()},p)}.isFailure)
 check(runCatching{PortableBackup.decode(b.copyOf(30),p)}.isFailure)
 check(runCatching{PortableBackup.encode(state,"short".toCharArray())}.isFailure)
 println("6 portable backup checks passed")
}
