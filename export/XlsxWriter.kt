package au.org.claimly.export

import au.org.claimly.contracts.BatchKind
import java.io.*
import java.util.zip.*
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.w3c.dom.Element
import org.w3c.dom.Document

/** Patches approved blank templates only; not a privacy sanitiser. */
object XlsxWriter {
    private const val NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val LIMIT = 50_000_000
    private fun parse(bytes: ByteArray): Document = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        // Android's Harmony DOM parser does not resolve external entities or expand DTD
        // entities. It reports DOCTYPE nodes but rejects the Xerces feature names.
        if (javaClass.name != "org.apache.harmony.xml.parsers.DocumentBuilderFactoryImpl") {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        }
    }.newDocumentBuilder().parse(ByteArrayInputStream(bytes)).also {
        require(it.doctype == null) { "DOCTYPE is not allowed in worksheet XML" }
    }
    private fun elements(doc: Document, name: String): List<Element> = doc.getElementsByTagNameNS(NS,name).let { n -> (0 until n.length).map { n.item(it) as Element } }
    private fun children(e: Element, name: String) = (0 until e.childNodes.length).map { e.childNodes.item(it) }.filter { it.namespaceURI == NS && it.localName == name }
    private fun serialize(doc: Document): ByteArray = ByteArrayOutputStream().also { TransformerFactory.newInstance().newTransformer().transform(DOMSource(doc),StreamResult(it)) }.toByteArray()
    fun write(template: InputStream, kind: BatchKind, plan: WorkbookPlan, headers: Map<String,CellValue> = emptyMap()): ByteArray {
        val mdba = kind == BatchKind.MDBA
        val inputCells = buildSet {
            for(r in if(mdba) 15..254 else 14..44) for(c in "ABGHI") add("$c$r")
            if(mdba) { add("N9"); for(r in 13..97) for(c in "LMPQ") add("$c$r") }
        }
        val headerCells = if(mdba) setOf("C9","I9","D10") else setOf("B9","I9","B10","I10","D11")
        require(plan.cells.keys.all { it in inputCells } && headers.keys.all { it in headerCells })
        val entries = linkedMapOf<String,ByteArray>(); var total = 0
        ZipInputStream(template).use { zip ->
            while(true) {
                val entry = zip.nextEntry ?: break
                require(entries.size < 2048 && entry.name !in entries)
                val out = ByteArrayOutputStream(); val buffer = ByteArray(8192)
                while(true) { val n = zip.read(buffer); if(n < 0) break; total += n; require(total <= LIMIT); out.write(buffer,0,n) }
                entries[entry.name] = out.toByteArray()
            }
        }
        val book = parse(entries.getValue("xl/workbook.xml"))
        val sheet = elements(book,"sheet").first()
        require(sheet.getAttribute("name") == if(mdba) "MDBA Claim" else "Expense Claim")
        val relId = sheet.getAttributeNS("http://schemas.openxmlformats.org/officeDocument/2006/relationships","id")
        val rels = parse(entries.getValue("xl/_rels/workbook.xml.rels"))
        val nodes = rels.getElementsByTagNameNS("http://schemas.openxmlformats.org/package/2006/relationships","Relationship")
        val rel = (0 until nodes.length).map { nodes.item(it) as Element }.single { it.getAttribute("Id") == relId }
        require(rel.getAttribute("TargetMode") != "External" && rel.getAttribute("Type").endsWith("/worksheet"))
        val target = rel.getAttribute("Target")
        val path = if(target.startsWith("/")) target.drop(1) else "xl/$target"
        require(path.startsWith("xl/worksheets/") && ".." !in path && path.endsWith(".xml"))
        val doc = parse(entries.getValue(path)); val all = elements(doc,"c"); val cells = all.associateBy { it.getAttribute("r") }; require(cells.size == all.size)
        val values = plan.cells + headers
        for(address in inputCells + headers.keys) {
            val cell = cells[address] ?: error("Missing template cell $address")
            require(children(cell,"f").isEmpty()) { "Formula in input cell $address" }
            for(name in listOf("v","is")) children(cell,name).forEach { cell.removeChild(it) }
            cell.removeAttribute("t")
            when(val value = values[address]) {
                is CellValue.Text -> { cell.setAttribute("t","inlineStr"); val inline = doc.createElementNS(NS,"is"); val text = doc.createElementNS(NS,"t"); text.setAttributeNS("http://www.w3.org/XML/1998/namespace","xml:space","preserve"); text.textContent=value.value; inline.appendChild(text); cell.appendChild(inline) }
                is CellValue.Number -> { val v=doc.createElementNS(NS,"v"); v.textContent=value.value.toPlainString(); cell.appendChild(v) }
                null -> Unit
            }
        }
        for(cell in all) if(children(cell,"f").isNotEmpty()) children(cell,"v").forEach { cell.removeChild(it) }
        val calc = elements(book,"calcPr").firstOrNull() ?: book.createElementNS(NS,"calcPr").also { book.documentElement.appendChild(it) }
        calc.setAttribute("fullCalcOnLoad","1"); calc.setAttribute("forceFullCalc","1"); calc.setAttribute("calcMode","auto")
        entries[path]=serialize(doc); entries["xl/workbook.xml"]=serialize(book)
        return ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { zip -> entries.forEach { (name,data) -> zip.putNextEntry(ZipEntry(name)); zip.write(data); zip.closeEntry() } } }.toByteArray()
    }
}
