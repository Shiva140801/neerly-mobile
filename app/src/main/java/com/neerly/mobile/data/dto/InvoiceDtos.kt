package com.neerly.mobile.data.dto

import java.math.BigDecimal

/** GET /customer/invoices/{orderId}/details — the shop's invoice for a delivered order (boards Invoice*). */
data class InvoiceDetailsDto(
    val orderId: String,
    /** TAX_INVOICE, or BILL_OF_SUPPLY when the shop has no GSTIN. */
    val documentType: String,
    val invoiceNumber: String,
    val orderNumber: String,
    /** ISO date (IST). */
    val invoiceDate: String,
    val sellerName: String,
    val sellerAddress: String,
    val sellerGstin: String? = null,
    val sellerFssai: String? = null,
    val buyerName: String,
    val buyerAddress: String,
    val lines: List<InvoiceLineDto> = emptyList(),
    val taxes: List<InvoiceTaxDto> = emptyList(),
    val total: BigDecimal,
    val paid: Boolean = true,
    val paymentMethod: String = "UPI",
    /** SUBSCRIPTION, EVENT or ONE_TIME. */
    val orderKind: String = "ONE_TIME",
    /** DEPOSIT_NOT_SALE or NO_DEPOSIT. */
    val depositNote: String = "NO_DEPOSIT",
    val helpRequestOpen: Boolean = false,
    /** The customer's tip for the driver — a footnote, not part of the shop's sale. */
    val tip: java.math.BigDecimal? = null
)

/** kind: ITEM, DELIVERY, CHARGE or DISCOUNT. [name], [swap] and [unitPrice] are set on items. */
data class InvoiceLineDto(
    val label: String,
    val quantity: Int,
    val amount: BigDecimal,
    val kind: String,
    val name: String? = null,
    val swap: Boolean = false,
    val unitPrice: BigDecimal? = null
)

data class InvoiceTaxDto(
    val hsn: String? = null,
    val taxableValue: BigDecimal,
    val ratePercent: BigDecimal,
    val cgst: BigDecimal? = null,
    val sgst: BigDecimal? = null,
    val igst: BigDecimal? = null,
    val halfRatePercent: BigDecimal
)
