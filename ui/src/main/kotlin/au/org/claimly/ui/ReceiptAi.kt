package au.org.claimly.ui

import au.org.claimly.contracts.DocumentRef
import au.org.claimly.contracts.Extraction

enum class ReceiptReadPreference { ASK, OFFLINE, AI }
data class ReceiptAiUsage(val requests: Long = 0, val inputTokens: Long = 0, val outputTokens: Long = 0)

interface ReceiptAi {
    suspend fun configured(): Boolean
    suspend fun setKey(key: String?)
    fun preference(): ReceiptReadPreference
    suspend fun setPreference(value: ReceiptReadPreference)
    fun usage(): ReceiptAiUsage
    suspend fun read(document: DocumentRef, onProgress: (Int) -> Unit): Extraction
}
