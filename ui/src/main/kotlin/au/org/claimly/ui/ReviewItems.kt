package au.org.claimly.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import au.org.claimly.contracts.ReviewedReceiptItem
import java.util.UUID

internal const val MAX_REVIEW_LINES = 500
internal fun signedCents(text: String): Long? = if (text.trim().startsWith('-'))
    cents(text.trim().drop(1))?.let { -it } else cents(text)

internal data class ReviewLine(
    val id: String, val description: String = "", val gross: String = "", val gst: String = "",
    val quantity: String = "", val unitPrice: String = "", val adjustment: Boolean = false,
    val suggestion: String? = null, val included: Boolean = true
) {
    fun reviewed(): ReviewedReceiptItem? {
        val total = signedCents(gross) ?: return null
        val tax = cents(gst)
        if (description.isBlank() || total == 0L || !adjustment && total < 0) return null
        if (gst.isNotBlank() && (adjustment || tax == null || tax > total)) return null
        if (quantity.isNotBlank() && quantity.toBigDecimalOrNull()?.signum() != 1) return null
        if (unitPrice.isNotBlank() && unitPrice.toBigDecimalOrNull()?.signum() !in 0..1) return null
        return ReviewedReceiptItem(id, description.trim(), total, tax, quantity.trim().ifBlank { null },
            unitPrice.trim().ifBlank { null }, adjustment)
    }
}

@Composable
internal fun ReviewItems(
    items: List<ReviewLine>, include: Boolean, setInclude: (Boolean) -> Unit,
    setItems: (List<ReviewLine>) -> Unit, limited: Boolean
) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    var edit by rememberSaveable { mutableStateOf<String?>(null) }
    val pageSize = 12
    Panel("Receipt items") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(include, setInclude)
            Text("Save reviewed line items")
        }
        if (limited) Text("Only the first $MAX_REVIEW_LINES candidate lines can be reviewed here. All evidence is kept in the original.")
        if (include) {
            val maxPage = (items.lastIndex.coerceAtLeast(0)) / pageSize
            val visiblePage = page.coerceIn(0, maxPage)
            Text("${items.count { it.included }} selected")
            items.drop(visiblePage * pageSize).take(pageSize).forEach { item ->
                key(item.id) {
                    fun update(next: ReviewLine) = setItems(items.map { if (it.id == item.id) next else it })
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(item.included, { update(item.copy(included = it)) })
                        TextButton(onClick = { edit = if (edit == item.id) null else item.id }) {
                            Text(item.description.ifBlank { "New line item" } + item.gross.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty())
                        }
                    }
                    if (edit == item.id) {
                        Field("Item description", item.description, { update(item.copy(description = it.take(240))) })
                        Field("Line total (AUD)", item.gross, { update(item.copy(gross = it.take(24))) })
                        Field("Item GST (AUD, optional)", item.gst, { update(item.copy(gst = it.take(24))) }, !item.adjustment)
                        Field("Quantity", item.quantity, { update(item.copy(quantity = it.take(24))) })
                        Field("Unit price (AUD)", item.unitPrice, { update(item.copy(unitPrice = it.take(24))) })
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(item.adjustment, { update(item.copy(adjustment = it, gst = if (it) "" else item.gst)) })
                            Text("Discount or refund")
                        }
                        item.suggestion?.let { Text("Suggestion: $it") }
                        TextButton(onClick = { setItems(items.filterNot { it.id == item.id }); edit = null }) { Text("Remove item") }
                    }
                }
            }
            if (maxPage > 0) Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(enabled = visiblePage > 0, onClick = { page = visiblePage - 1 }) { Text("Previous items") }
                Text("${visiblePage + 1}/${maxPage + 1}")
                TextButton(enabled = visiblePage < maxPage, onClick = { page = visiblePage + 1 }) { Text("Next items") }
            }
            OutlinedButton(enabled = items.size < MAX_REVIEW_LINES, onClick = {
                val id = UUID.randomUUID().toString()
                setItems(items + ReviewLine(id))
                page = items.size / pageSize
                edit = id
            }) { Text("Add item") }
        }
    }
}
