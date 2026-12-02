package au.org.claimly.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import au.org.claimly.contracts.BatchKind
import au.org.claimly.contracts.ClaimKind
import au.org.claimly.contracts.DocumentRef
import au.org.claimly.contracts.Invoice
import au.org.claimly.data.Ledger
import au.org.claimly.data.MemoryLedger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AllocationFlowTest {
    @get:Rule val compose = createComposeRule()

    @Test fun newDraftKeepsEditedAllocationAndUsesTheSelectedDraft() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val runtime = runBlocking { (context.applicationContext as ClaimlyApplication).runtime.await() }
        val ledger = Ledger(MemoryLedger())
        val invoice = Invoice("receipt", DocumentRef("synthetic-receipt"), "Synthetic Store", "2026-11-01", 12000, 1000)
        ledger.saveInvoice(invoice)
        val existing = ledger.createBatch(BatchKind.MDBA)
        compose.setContent {
            ClaimlyRoot(ledger, runtime.services.storage, runtime.documents.engine, runtime.services.configuration)
        }

        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText("Import receipt") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithText("Receipts").filter(hasClickAction()).onFirst().performClick()
        compose.onNodeWithText("Allocate to claim").performScrollTo().performClick()
        compose.onNodeWithText("MDBA").performScrollTo().performClick()
        val gross = compose.onNode(hasSetTextAction() and hasText("Claim gross (AUD)"))
        val gst = compose.onNode(hasSetTextAction() and hasText("Allocated invoice GST (AUD)"))
        gross.performScrollTo().performTextReplacement("121.00")
        compose.onNodeWithText("Confirm allocation").performScrollTo().assertIsNotEnabled()
        gross.performScrollTo().performTextReplacement("45.25")
        gst.performScrollTo().performTextReplacement("4.10")

        compose.onNodeWithText("Create new draft").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("MDBA claim 2").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("MDBA claim 2").performScrollTo().assertIsSelected()
        gross.performScrollTo().assertTextContains("45.25")
        gst.performScrollTo().assertTextContains("4.10")
        compose.onNodeWithText("Synthetic Store").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Confirm allocation").performScrollTo().assertIsEnabled().performClick()

        compose.waitUntil(10_000) { ledger.snapshot().batches.values.any { it.expenses.isNotEmpty() } }
        val snapshot = ledger.snapshot()
        assertEquals(invoice, snapshot.invoices.getValue(invoice.id))
        assertEquals(0, snapshot.batches.getValue(existing.id).expenses.size)
        val saved = snapshot.batches.values.single { it.id != existing.id }.expenses.single()
        assertEquals(invoice.id, saved.invoiceId)
        assertEquals(ClaimKind.EMPLOYMENT, saved.kind)
        assertEquals(4525L, saved.grossCents)
        assertEquals(410L, saved.gstCents)
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText("Back to claims") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithText("Receipts").filter(hasClickAction()).onFirst().performClick()
        compose.onNodeWithText("AUD $74.75 remaining").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Partially allocated (1)").performScrollTo().performClick()
        compose.onNodeWithText("Synthetic Store").performScrollTo().assertIsDisplayed()
    }

}
