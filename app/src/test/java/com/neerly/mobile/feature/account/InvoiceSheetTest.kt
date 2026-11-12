package com.neerly.mobile.feature.account

import com.neerly.mobile.data.dto.InvoiceDetailsDto
import com.neerly.mobile.data.dto.InvoiceLineDto
import com.neerly.mobile.data.dto.InvoiceTaxDto
import com.neerly.mobile.support.TestStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale

/** The invoice copy, checked word for word against boards Invoice, Invoice04160 and Invoice04194. */
class InvoiceSheetTest {
    private fun sheet(d: InvoiceDetailsDto) = d.toSheet(Locale.ENGLISH) { id, args -> TestStrings.get(id, *args) }

    private val board = InvoiceDetailsDto(
        orderId = "o1", documentType = "TAX_INVOICE", invoiceNumber = "INV/SB/26-27/0418", orderNumber = "BND-26-04188",
        invoiceDate = "2026-11-04", sellerName = "Sri Balaji Water", sellerAddress = "Film Nagar Main Rd, Hyd 500096",
        sellerGstin = "36ABKFS4471M1ZQ", sellerFssai = "10019011000256", buyerName = "Shiva Sai",
        buyerAddress = "204, Lakshmi Residency, Road No. 12, Hyd 500033",
        lines = listOf(
            InvoiceLineDto("20L Plain jar (swap)", 2, BigDecimal("120.00"), "ITEM", "20L Plain jar", swap = true, unitPrice = BigDecimal("60.00")),
            InvoiceLineDto("Delivery", 1, BigDecimal("0.00"), "DELIVERY")),
        taxes = listOf(InvoiceTaxDto("2201", BigDecimal("101.69"), BigDecimal("18"), BigDecimal("9.15"), BigDecimal("9.16"), null, BigDecimal("9"))),
        total = BigDecimal("120.00"), paid = true, paymentMethod = "WALLET", orderKind = "SUBSCRIPTION", depositNote = "DEPOSIT_NOT_SALE")

    @Test
    fun boardInvoice_readsExactlyLikeTheBoard() {
        val s = sheet(board)
        assertEquals("Tax invoice", s.title); assertEquals("INV/SB/26-27/0418", s.number)
        assertEquals(listOf("Film Nagar Main Rd, Hyd 500096", "GSTIN 36ABKFS4471M1ZQ · FSSAI 10019011000256"), s.sellerLines)
        assertEquals("Order BND-26-04188", s.orderLine); assertEquals("Wed 4 Nov 2026", s.date)
        assertEquals(listOf(
            InvoiceSheet.Row("20L Plain jar (swap)", "2", "₹120.00", false),
            InvoiceSheet.Row("Delivery", "1", "₹0.00", false),
            InvoiceSheet.Row("Taxable value · HSN 2201", null, "₹101.69", true),
            InvoiceSheet.Row("CGST 9% (incl.)", null, "₹9.15", true),
            InvoiceSheet.Row("SGST 9% (incl.)", null, "₹9.16", true)), s.rows)
        assertEquals("Total paid", s.totalLabel); assertEquals("₹120.00", s.total)
        assertEquals("Paid from Boondh wallet · subscription delivery. Jar deposit is not a sale and is not included.", s.footnote)
        assertEquals("INV-SB-26-27-0418.pdf", s.fileName)
    }

    @Test
    fun board04160_eachPrice_upi_oneTime_noDeposit() {
        val s = sheet(board.copy(
            lines = listOf(InvoiceLineDto("x", 4, BigDecimal("240.00"), "ITEM", "5L Mineral can", unitPrice = BigDecimal("60.00")),
                InvoiceLineDto("Delivery", 1, BigDecimal.ZERO, "DELIVERY")),
            paymentMethod = "UPI", orderKind = "ONE_TIME", depositNote = "NO_DEPOSIT", invoiceDate = "2026-10-31"))
        assertEquals("5L Mineral can (₹60 each)", s.rows[0].label)
        assertEquals("Sat 31 Oct 2026", s.date)
        assertEquals("Paid by UPI · one-time order. These items aren't returnable, so there is no deposit.", s.footnote)
    }

    @Test
    fun board04194_openHelpRequest_isNoted() {
        assertTrue(sheet(board.copy(helpRequestOpen = true)).footnote.endsWith("not included. A help request is open for this order."))
    }

    @Test
    fun billOfSupply_hasNoTaxRows_andSaysWhy() {
        val s = sheet(board.copy(documentType = "BILL_OF_SUPPLY", sellerGstin = null, taxes = emptyList()))
        assertEquals("Bill of supply", s.title)
        assertFalse(s.rows.any { it.muted })
        assertEquals(listOf("Film Nagar Main Rd, Hyd 500096", "FSSAI 10019011000256"), s.sellerLines)
        assertTrue(s.footnote.contains("isn't registered for GST"))
    }

    @Test
    fun interState_discount_andCashDue() {
        val s = sheet(board.copy(
            lines = board.lines + InvoiceLineDto("Promo", 1, BigDecimal("-10.00"), "DISCOUNT"),
            taxes = listOf(InvoiceTaxDto("2201", BigDecimal("93.22"), BigDecimal("18"), null, null, BigDecimal("16.78"), BigDecimal("9"))),
            total = BigDecimal("110.00"), paid = false, paymentMethod = "COD"))
        assertEquals(InvoiceSheet.Row("Promo discount", "1", "−₹10.00", false), s.rows[2])
        assertEquals("IGST 18% (incl.)", s.rows.last().label)
        assertEquals("Total payable", s.totalLabel)
        assertTrue(s.footnote.startsWith("To be paid in cash"))
    }

    @Test
    fun paise_groupsTheIndianWay() {
        assertEquals("₹1,24,500.50", BigDecimal("124500.5").paise())
        assertEquals("₹0.00", BigDecimal.ZERO.paise())
    }
}
