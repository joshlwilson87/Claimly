package au.org.claimly.app

import au.org.claimly.contracts.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AiReceiptProtocolTest {
    private val extraction = Extraction(
        listOf(Candidate(1200L), Candidate(1500L)), listOf(Candidate(100L)), emptyList(),
        listOf(Candidate("Synthetic store")),
        listOf(ItemCandidate("line", "Petrol 4111 1111 1111 1111 person@example.net", 1200, null, emptyList())),
        emptyList(), ReceiptDetails("51824753556", "Private receipt reference", 1100, "visa")
    )

    @Test fun validatesOnlyExistingCandidatesAndItemIds() {
        val protocol = AiReceiptProtocol(extraction)
        val result = protocol.parseSuggestion(
            """{"merchant_index":0,"total_index":1,"gst_index":0,"categories":[{"item_index":0,"category":"VEHICLE"}]}"""
        )
        assertEquals(ReceiptAiSuggestionExpected, result.categories)
        assertEquals(1500L, result.totalCents)
        assertEquals(100L, result.gstCents)
        listOf(
            """{"merchant_index":0,"total_index":2,"gst_index":-1,"categories":[]}""",
            """{"merchant_index":"0","total_index":0,"gst_index":-1,"categories":[]}""",
            """{"merchant_index":0,"total_index":0,"gst_index":0,"categories":[],"tax":1}""",
            """{"merchant_index":0,"total_index":0,"gst_index":0,"categories":[{"item_index":0,"category":"APPROVE"}]}""",
            """{"merchant_index":0,"total_index":0,"gst_index":0,"categories":[{"item_index":0,"category":"PERSONAL"},{"item_index":0,"category":"VEHICLE"}]}"""
        ).forEach { raw -> assertTrue(runCatching { protocol.parseSuggestion(raw) }.isFailure) }
        assertTrue(runCatching {
            protocol.parseResponse("""{"choices":[{"finish_reason":"length","message":{"content":"incomplete"}}]}""")
        }.isFailure)
    }

    @Test fun sendsLimitedSanitizedCandidatesWithoutReceiptIdentifiers() {
        val request = AiReceiptProtocol(extraction).request()
        val body = JSONObject(request.getJSONArray("messages").getJSONObject(1).getString("content"))
        assertFalse(request.getBoolean("store"))
        assertEquals(setOf("merchants", "totals_cents", "gst_candidates_cents", "items"), body.keys().asSequence().toSet())
        val serialized = body.toString()
        listOf("4111", "person@example.net", "51824753556", "Private receipt reference", "visa").forEach {
            assertFalse(serialized.contains(it))
        }
    }

    private companion object {
        val ReceiptAiSuggestionExpected = mapOf("line" to ClaimKind.VEHICLE)
    }
}
