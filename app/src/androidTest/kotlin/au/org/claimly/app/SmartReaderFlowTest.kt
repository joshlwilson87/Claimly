package au.org.claimly.app

import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import au.org.claimly.contracts.*
import au.org.claimly.ui.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class SmartReaderFlowTest {
    @get:Rule val compose = createComposeRule()
    private val aiCalls = AtomicInteger()
    private val offlineCalls = AtomicInteger()
    private val reading = Extraction(listOf(Candidate(700L)), listOf(Candidate(0L)), listOf(Candidate("2026-12-04")),
        listOf(Candidate("Synthetic Café")), listOf(ItemCandidate("milk", "Milk", 700, 0, emptyList())), emptyList())

    @Test fun preferredAiReadsBeforeOfflineOcr() = exercise(ReceiptReadPreference.AI, fail = false) {
        await("Review receipt")
        compose.onNode(hasSetTextAction() and hasText("Merchant")).assertTextContains("Synthetic Café")
        assertEquals(1, aiCalls.get())
        assertEquals(0, offlineCalls.get())
    }

    @Test fun asksBeforeSendingImagesAndOffersOfflineFallbackOnFailure() =
        exercise(ReceiptReadPreference.ASK, fail = true) {
            await("Read with AI")
            assertEquals(0, aiCalls.get())
            compose.onNodeWithText("Read with AI").performScrollTo().performClick()
            compose.onNodeWithText("Send receipt images to OpenAI?").assertExists()
            assertEquals(0, aiCalls.get())
            compose.onNodeWithText("Send images and read").performClick()
            await("Synthetic connection failure")
            compose.onNodeWithText("Read offline").performScrollTo().performClick()
            await("Review receipt")
            assertEquals(1, aiCalls.get())
            assertEquals(1, offlineCalls.get())
        }

    private fun exercise(preference: ReceiptReadPreference, fail: Boolean, test: () -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val directory = File(context.cacheDir, "claimly-capture").apply { mkdirs() }
        val file = File.createTempFile("reader-test-", ".jpg", directory)
        try {
            instrumentation.context.assets.open("orientation-1.jpg").use { input -> file.outputStream().use { input.copyTo(it) } }
            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
            val owner = object : ActivityResultRegistryOwner {
                override val activityResultRegistry = object : ActivityResultRegistry() {
                    override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>,
                                                 input: I, options: ActivityOptionsCompat?) {
                        check(contract is ActivityResultContracts.OpenDocument)
                        dispatchResult(requestCode, uri)
                    }
                }
            }
            val actions = object : ClaimActions by MockClaimActions() {
                override suspend fun extract(document: DocumentRef): Extraction {
                    offlineCalls.incrementAndGet()
                    return reading.copy(items = emptyList(), warnings = listOf("Synthetic offline result"))
                }
            }
            val platform = object : ClaimlyPlatform {
                override val receiptAi = object : ReceiptAi {
                    override suspend fun configured() = true
                    override suspend fun setKey(key: String?) = Unit
                    override fun preference() = preference
                    override suspend fun setPreference(value: ReceiptReadPreference) = Unit
                    override fun usage() = ReceiptAiUsage()
                    override suspend fun read(document: DocumentRef, onProgress: (Int) -> Unit): Extraction {
                        aiCalls.incrementAndGet()
                        onProgress(1)
                        if (fail) error("Synthetic connection failure")
                        return reading
                    }
                }
                override suspend fun createCapture(): Uri = error("Unexpected camera")
                override suspend fun releaseCapture(uri: Uri) = Unit
                override suspend fun shareExport(result: ExportResult) = Unit
                override suspend fun saveExport(result: ExportResult, kind: ExportFileKind, index: Int, destination: Uri) = Unit
            }
            compose.setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { ClaimlyApp(actions, platform) }
            }
            compose.waitUntil(15_000) {
                compose.onAllNodes(hasText("Import receipt") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Import receipt").performScrollTo().performClick()
            test()
        } finally { file.delete() }
    }

    private fun await(label: String) {
        compose.waitUntil(20_000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    }
}
