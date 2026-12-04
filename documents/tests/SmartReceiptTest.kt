package au.org.claimly.documents

import au.org.claimly.contracts.*
import au.org.claimly.data.*

private fun rows(page: Int, vararg entries: String): List<ReceiptLine> = entries.mapIndexed { index, line ->
    val top = .12 + index * .75 / entries.size
    ReceiptLine(line, listOf(PageRect(page, .1, top, .9, top + .027)))
}

fun main() {
    val first = rows(0, "Demo Service Station", "ABN 51 824 753 556", "Receipt No: RT-17", "24/11/2026",
        "Petrol U91 20 L @ 1.900 38.00", "Milk GST-free 4.00", "Coffee 6.00", "Coffee 6.00", "Safety gloves 12.00")
    val second = rows(1, "Milk GST-free 4.00", "Coffee 6.00", "Coffee 6.00", "Safety gloves 12.00",
        "Discount -2.00", "Subtotal 66.00", "Total 64.00", "GST 5.82", "EFTPOS 64.00")
    val overlap = SectionOverlap.reconcile(listOf(first, second))
    check(!overlap.uncertain && overlap.lines.count { it.text == "Coffee 6.00" } == 2)
    check(overlap.lines.first { it.text == "Coffee 6.00" }.regions.map { it.page } == listOf(0, 1))

    val parsed = LocalReceiptIntelligence.interpret(overlap.lines, emptyList())
    check(parsed.details == ReceiptDetails("51824753556", "RT-17", 6600, "eftpos"))
    check(parsed.totals.single().value == 6400L && parsed.taxes.single().value == 582L)
    check(parsed.items.first().let { it.quantity == "20" && it.unitPrice == "1.900" && it.suggestedKind == ClaimKind.VEHICLE })
    check(parsed.items.single { it.description.contains("Milk") }.gstCents == 0L)
    check(parsed.items.single { it.description.contains("Discount") }.let { it.adjustment && it.grossCents == -200L })
    check(parsed.warnings.none { it.contains("not reconcile") })

    val third = rows(2, "Subtotal 66.00", "Total 64.00", "GST 5.82", "EFTPOS 64.00", "Thank you", "Keep this receipt")
    val multi = SectionOverlap.reconcile(listOf(first, second, third))
    check(!multi.uncertain && multi.lines.count { it.text == "Total 64.00" } == 1)
    check(multi.lines.last().text == "Keep this receipt")
    val distorted = second.mapIndexed { index, line ->
        if (index != 1) line else line.copy(regions = line.regions.map { it.copy(top = .48, bottom = .52) })
    }
    check(SectionOverlap.reconcile(listOf(first, distorted)).uncertain)

    val repeated = SectionOverlap.reconcile(listOf(rows(0, "Coffee 6.00", "Coffee 6.00", "Coffee 6.00"),
        rows(1, "Coffee 6.00", "Coffee 6.00", "Coffee 6.00")))
    check(repeated.uncertain && repeated.lines.size == 6)
    val missing = SectionOverlap.reconcile(listOf(first, rows(1, "Refund -4.00", "Total 100.00")))
    check(missing.uncertain && missing.lines.size == first.size + 2)
    val uncertain = LocalReceiptIntelligence.interpret(rows(0, "Work boots 2 x 10.00 15.00", "Subtotal 15.00",
        "Total 25.00"), listOf("Check section overlap"))
    check(uncertain.taxes.isEmpty())
    check(uncertain.warnings.any { "quantity and unit price" in it } && uncertain.warnings.any { "do not reconcile" in it })
    check(uncertain.items.first().suggestedKind == ClaimKind.EMPLOYMENT)

    val exempt = LocalReceiptIntelligence.interpret(rows(0, "Synthetic Grocer", "2026-11-24",
        "Bread 5.00", "Refund 2.00 CR", "Total 3.00", "GST-free sale"), emptyList())
    check(exempt.dates.single().value == "2026-11-24" && exempt.taxes.single().value == 0L)
    check(exempt.items.any { it.adjustment && it.grossCents == -200L })

    val ledger = Ledger(MemoryLedger())
    val receipt = Invoice("receipt", DocumentRef("demo"), "Store", "2026-11-24", 6400, 582, parsed.details)
    val items = parsed.items.map {
        InvoiceItem(receipt.id, it.id, it.grossCents, it.gstCents, it.description, it.quantity, it.unitPrice, it.adjustment)
    }
    ledger.saveReviewedInvoice(receipt, items)
    val snapshot = ledger.snapshot()
    check(LedgerCodec.decode(LedgerCodec.encode(snapshot)) == snapshot)
    RestoreStore.validateLedger(snapshot)
    val claim = ledger.createBatch(BatchKind.MDBA)
    val item = items.first { it.description == "Coffee" }
    val expense = Expense("one", receipt.id, ClaimKind.EMPLOYMENT, receipt.date, "Coffee", 600, 0, null, null,
        allocations = listOf(Allocation(item.id, 600, 0)))
    ledger.saveExpense(claim.id, expense)
    check(runCatching { ledger.saveExpense(claim.id, expense.copy(id = "duplicate")) }.isFailure)
    check(runCatching { ledger.saveExpense(claim.id, expense.copy(id = "mismatch", grossCents = 500)) }.isFailure)

    println("Smart receipt checks passed (overlap, repeats, metadata, units, GST-free, discounts, limits, ledger round trip)")
}
