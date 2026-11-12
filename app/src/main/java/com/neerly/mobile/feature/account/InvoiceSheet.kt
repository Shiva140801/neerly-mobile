package com.neerly.mobile.feature.account

import com.neerly.mobile.R
import com.neerly.mobile.data.dto.InvoiceDetailsDto
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Everything the invoice says, in the app's language, as plain rows — drawn once by Compose
 * (InvoiceScreen) and once onto a PDF page (InvoicePdf), so the two can never disagree.
 */
data class InvoiceSheet(
    val title: String,
    val number: String,
    val soldByLabel: String,
    val sellerName: String,
    val sellerLines: List<String>,
    val billedToLabel: String,
    val buyerName: String,
    val buyerLines: List<String>,
    val orderLine: String,
    val date: String,
    val headItem: String,
    val headQty: String,
    val headAmount: String,
    val rows: List<Row>,
    val totalLabel: String,
    val total: String,
    val footnote: String,
    val fileName: String
) {
    /** [qty] null for the tax rows, which are also [muted]. */
    data class Row(val label: String, val qty: String?, val amount: String, val muted: Boolean)
}

/** [s] is getString(id, args) — the screen passes the context's, tests a fake. */
fun InvoiceDetailsDto.toSheet(locale: Locale, s: (Int, Array<out Any>) -> String): InvoiceSheet {
    fun str(id: Int, vararg a: Any) = s(id, a)
    val rows = buildList {
        lines.forEach { l ->
            val label = when (l.kind) {
                "DELIVERY" -> str(R.string.inv_line_delivery)
                "CHARGE" -> str(R.string.inv_line_busy)
                "DISCOUNT" -> str(R.string.inv_line_discount)
                else -> {
                    val name = l.name ?: l.label
                    when {
                        l.swap -> str(R.string.inv_line_swap, name)
                        l.quantity > 1 && l.unitPrice != null -> str(R.string.inv_line_each, name, l.unitPrice.rupeesWholeInvoice())
                        else -> name
                    }
                }
            }
            add(InvoiceSheet.Row(label, l.quantity.toString(), l.amount.paise(), muted = false))
        }
        taxes.forEach { t ->
            add(InvoiceSheet.Row(t.hsn?.let { str(R.string.inv_taxable_hsn, it) } ?: str(R.string.inv_taxable),
                null, t.taxableValue.paise(), muted = true))
            if (t.igst != null) add(InvoiceSheet.Row(str(R.string.inv_igst, t.ratePercent.pct()), null, t.igst.paise(), true))
            else {
                add(InvoiceSheet.Row(str(R.string.inv_cgst, t.halfRatePercent.pct()), null, (t.cgst ?: BigDecimal.ZERO).paise(), true))
                add(InvoiceSheet.Row(str(R.string.inv_sgst, t.halfRatePercent.pct()), null, (t.sgst ?: BigDecimal.ZERO).paise(), true))
            }
        }
    }
    val pay = when (paymentMethod) {
        "COD" -> str(if (paid) R.string.inv_pay_cash else R.string.inv_pay_cash_due)
        "WALLET" -> str(R.string.inv_pay_wallet)
        "CARD" -> str(R.string.inv_pay_card)
        else -> str(R.string.inv_pay_upi)
    }
    val kind = str(when (orderKind) { "SUBSCRIPTION" -> R.string.inv_kind_sub; "EVENT" -> R.string.inv_kind_event; else -> R.string.inv_kind_once })
    val notes = listOfNotNull(
        str(if (depositNote == "DEPOSIT_NOT_SALE") R.string.inv_deposit_not_sale else R.string.inv_no_deposit),
        str(R.string.inv_bill_of_supply_note).takeIf { documentType == "BILL_OF_SUPPLY" },
        str(R.string.inv_help_open).takeIf { helpRequestOpen },
        tip?.takeIf { it.signum() > 0 }?.let { str(R.string.inv_tip_note, "₹" + it.setScale(0, java.math.RoundingMode.HALF_UP).toPlainString()) }
    )
    val ids = listOfNotNull(sellerGstin?.let { str(R.string.inv_gstin, it) }, sellerFssai?.let { str(R.string.inv_fssai, it) })
    return InvoiceSheet(
        title = str(if (documentType == "BILL_OF_SUPPLY") R.string.inv_title_bill_of_supply else R.string.inv_title_tax),
        number = invoiceNumber,
        soldByLabel = str(R.string.inv_sold_by), sellerName = sellerName,
        sellerLines = listOf(sellerAddress).filter { it.isNotBlank() } + listOfNotNull(ids.takeIf { it.isNotEmpty() }?.joinToString(" · ")),
        billedToLabel = str(R.string.inv_billed_to), buyerName = buyerName,
        buyerLines = listOf(buyerAddress).filter { it.isNotBlank() },
        orderLine = str(R.string.inv_order, orderNumber),
        date = runCatching { LocalDate.parse(invoiceDate.take(10)).format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", locale)) }
            .getOrDefault(invoiceDate),
        headItem = str(R.string.inv_col_item), headQty = str(R.string.inv_col_qty), headAmount = str(R.string.inv_col_amount),
        rows = rows,
        totalLabel = str(if (paid) R.string.inv_total_paid else R.string.inv_total_payable),
        total = total.paise(),
        footnote = str(R.string.inv_footnote, pay, kind, notes.joinToString(" ")),
        fileName = invoiceNumber.replace('/', '-') + ".pdf"
    )
}

/** Invoices always show paise: "₹1,240.00", "−₹10.00" (Indian grouping). */
internal fun BigDecimal.paise(): String {
    val v = setScale(2, RoundingMode.HALF_UP).abs()
    val digits = v.toBigInteger().toString()
    val grouped = if (digits.length <= 3) digits else
        digits.dropLast(3).reversed().chunked(2).joinToString(",").reversed() + "," + digits.takeLast(3)
    val p = v.remainder(BigDecimal.ONE).movePointRight(2).toInt()
    return (if (signum() < 0) "−₹" else "₹") + grouped + "." + "%02d".format(Locale.ROOT, p)
}

private fun BigDecimal.rupeesWholeInvoice() = "₹" + setScale(0, RoundingMode.HALF_UP).toPlainString()
private fun BigDecimal.pct() = stripTrailingZeros().toPlainString()
