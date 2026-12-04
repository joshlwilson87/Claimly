package au.org.claimly.ui

import au.org.claimly.contracts.ClaimKind
import au.org.claimly.contracts.Extraction

data class ReceiptAiSuggestion(
    val merchant: String?, val totalCents: Long?, val gstCents: Long?, val categories: Map<String, ClaimKind>
)

interface ReceiptAi {
    suspend fun configured(): Boolean
    suspend fun setKey(key: String?)
    suspend fun suggest(extraction: Extraction): ReceiptAiSuggestion
}
