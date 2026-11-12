package com.neerly.mobile.feature.account

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neerly.mobile.R
import com.neerly.mobile.core.design.*
import com.neerly.mobile.core.util.AppLocale
import com.neerly.mobile.core.util.userMessage
import com.neerly.mobile.data.api.NeerlyApi
import com.neerly.mobile.data.dto.InvoiceDetailsDto
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

// ============================== Invoice (57 · Invoice / Invoice04160 / Invoice04194) ==============================

@HiltViewModel
class InvoiceViewModel @Inject constructor(private val api: NeerlyApi, saved: SavedStateHandle, private val strings: com.neerly.mobile.core.util.Strings) : ViewModel() {
    private val orderId: String = checkNotNull(saved["orderId"])
    val invoice = MutableStateFlow<InvoiceDetailsDto?>(null)
    val error = MutableStateFlow<String?>(null)
    init { load() }
    fun load() { viewModelScope.launch {
        error.value = null
        runCatching { api.invoiceDetails(orderId) }.onSuccess { invoice.value = it }
            .onFailure { error.value = it.userMessage("invoice", R.string.acct_invoice_not_ready, strings) }
    } }
}

/**
 * The shop's invoice, laid out like the boards: back chevron with Share / Download PDF on one
 * line, then one paper card — title + number with the wordmark, Sold by | Billed to side by
 * side, order number | date, Item / Qty / Amount rows, tax rows in grey, a heavy rule, the
 * total, and the footnote. The PDF draws the same [InvoiceSheet].
 */
@Composable
fun InvoiceScreen(onBack: () -> Unit, vm: InvoiceViewModel = hiltViewModel()) {
    val invoice by vm.invoice.collectAsState(); val error by vm.error.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheet = remember(invoice, AppLocale.activeTag) {
        invoice?.toSheet(AppLocale.locale) { id, args -> context.getString(id, *args) }
    }
    val failed = stringResource(R.string.inv_pdf_failed)
    val saved = stringResource(R.string.inv_saved)
    val shareTitle = stringResource(R.string.inv_share_title)
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val s = sheet ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)?.use { InvoicePdf.write(s, it, androidx.core.content.ContextCompat.getDrawable(context, R.drawable.boondh_logo)) } ?: error("no stream") }.isSuccess
            }
            Toast.makeText(context, if (ok) saved else failed, Toast.LENGTH_SHORT).show()
        }
    }

    Column(Modifier.fillMaxSize().background(NeerlyColors.Canvas).verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            BackChevron(onBack, stringResource(R.string.acct_order))
            Spacer(Modifier.weight(1f))
            if (sheet != null) {
                OutlinedButton(onClick = { scope.launch { shareInvoice(context, sheet, shareTitle, failed) } },
                    shape = RoundedCornerShape(999.dp), modifier = Modifier.heightIn(min = 44.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, NeerlyColors.Ink400),
                    contentPadding = PaddingValues(horizontal = 18.dp)) {
                    Text(stringResource(R.string.inv_share), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = NeerlyColors.Ink900)
                }
                Spacer(Modifier.width(8.dp))
                Button(onClick = { save.launch(sheet.fileName) }, shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.heightIn(min = 44.dp), contentPadding = PaddingValues(horizontal = 18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NeerlyColors.Ink900, contentColor = NeerlyColors.Paper)) {
                    Text(stringResource(R.string.inv_download), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        when {
            sheet != null -> InvoiceCard(sheet)
            error != null -> LoadState(false, error, vm::load)
            else -> LoadState(true, null, {})
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun InvoiceCard(s: InvoiceSheet) {
    Column(Modifier.fillMaxWidth().shadow(2.dp, RoundedCornerShape(6.dp))
        .background(NeerlyColors.Paper, RoundedCornerShape(6.dp)).padding(18.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(s.title, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 22.sp,
                    color = NeerlyColors.Ink900, modifier = Modifier.semantics { heading() })
                Text(s.number, fontSize = 14.sp, color = NeerlyColors.Ink600)
            }
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.boondh_logo),
                stringResource(R.string.app_name), Modifier.padding(top = 4.dp).height(24.dp))
        }
        Rule()
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Party(s.soldByLabel, s.sellerName, s.sellerLines, Modifier.weight(1f))
            Party(s.billedToLabel, s.buyerName, s.buyerLines, Modifier.weight(1f))
        }
        Rule()
        Row {
            Text(s.orderLine, fontSize = 14.sp, color = NeerlyColors.Ink600, modifier = Modifier.weight(1f))
            Text(s.date, fontSize = 14.sp, color = NeerlyColors.Ink600)
        }
        Spacer(Modifier.height(12.dp))
        Line(s.headItem, s.headQty, s.headAmount, color = NeerlyColors.Ink600, weight = FontWeight.Bold)
        s.rows.forEach { r ->
            Line(r.label, r.qty.orEmpty(), r.amount, color = if (r.muted) NeerlyColors.Ink600 else NeerlyColors.Ink900)
        }
        HorizontalDivider(Modifier.padding(top = 10.dp), thickness = 1.5.dp, color = NeerlyColors.Ink900)
        Row(Modifier.padding(top = 12.dp)) {
            Text(s.totalLabel, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900, modifier = Modifier.weight(1f))
            Text(s.total, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
        }
        Text(s.footnote, fontSize = 13.sp, lineHeight = 18.sp, color = NeerlyColors.Ink600, modifier = Modifier.padding(top = 12.dp))
    }
}

@Composable
private fun Rule() = HorizontalDivider(Modifier.padding(vertical = 14.dp), color = NeerlyColors.Ink200)

@Composable
private fun Party(label: String, name: String, lines: List<String>, modifier: Modifier) = Column(modifier) {
    Text(label, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = NeerlyColors.Ink900)
    Text(name, fontSize = 14.sp, color = NeerlyColors.Ink900)
    lines.forEach { Text(it, fontSize = 14.sp, lineHeight = 19.sp, color = NeerlyColors.Ink600) }
}

/** Item | Qty | Amount — fixed right columns so the figures line up down the card. */
@Composable
private fun Line(label: String, qty: String, amount: String, color: androidx.compose.ui.graphics.Color, weight: FontWeight = FontWeight.Normal) =
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Text(label, fontSize = 15.sp, fontWeight = weight, color = color, modifier = Modifier.weight(1f))
        Text(qty, fontSize = 15.sp, fontWeight = weight, color = color, textAlign = TextAlign.End, modifier = Modifier.width(44.dp))
        Text(amount, fontSize = 15.sp, fontWeight = weight, color = color, textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 84.dp))
    }

/** Writes the PDF into the app cache and offers it to the share sheet (`<app>.photos`, `invoice-files/`). */
private suspend fun shareInvoice(context: Context, sheet: InvoiceSheet, title: String, failed: String) {
    val file = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "invoice-files").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            File(dir, sheet.fileName).also { f -> f.outputStream().use { InvoicePdf.write(sheet, it, androidx.core.content.ContextCompat.getDrawable(context, R.drawable.boondh_logo)) } }
        }.getOrNull()
    }
    if (file == null) { Toast.makeText(context, failed, Toast.LENGTH_SHORT).show(); return }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.photos", file)
    val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, "${sheet.title} ${sheet.number}").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(Intent.createChooser(send, title)) }
}
