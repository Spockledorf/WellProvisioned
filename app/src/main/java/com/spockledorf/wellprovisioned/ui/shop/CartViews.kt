package com.spockledorf.wellprovisioned.ui.shop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.domain.cart.CartTotals
import com.spockledorf.wellprovisioned.domain.model.Price
import com.spockledorf.wellprovisioned.domain.model.UnitDef
import com.spockledorf.wellprovisioned.domain.quantity.QuantityFormatter
import com.spockledorf.wellprovisioned.ui.components.UnitMenu
import com.spockledorf.wellprovisioned.ui.components.shortLabel
import com.spockledorf.wellprovisioned.ui.settings.formatPercent
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme

/** "$5.58", or "$3.49/lb × 1.6 lb" with [detailed] for a per-unit price. */
@Composable
internal fun priceText(price: Price, detailed: Boolean): String {
    val total = PhoneCurrency.format(price.totalCents())
    if (!detailed || price !is Price.PerUnit) return total
    val amount = QuantityFormatter.formatAmount(price.amount, useDecimals = true)
    val unit = price.unit
    val each = unit == null || unit.id == "each"
    return if (each) {
        stringResource(R.string.cart_per_each, PhoneCurrency.format(price.unitCents), amount, total)
    } else {
        stringResource(R.string.cart_per_unit, PhoneCurrency.format(price.unitCents), unit.shortLabel(), amount, total)
    }
}

/** The cart under the list: subtotal, estimated tax and estimated total. */
@Composable
internal fun CartBar(cart: CartTotals, taxPercent: Double, modifier: Modifier = Modifier) {
    Surface(tonalElevation = 3.dp, modifier = modifier.fillMaxWidth().testTag(ShopTags.CART)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val items = cart.pricedCount + cart.unpricedCount
            CartLine(pluralStringResource(R.plurals.cart_subtotal, items, items), PhoneCurrency.format(cart.subtotalCents))
            if (cart.unpricedCount > 0) {
                Text(
                    pluralStringResource(R.plurals.cart_unpriced, cart.unpricedCount, cart.unpricedCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            cart.taxCents?.let { tax ->
                CartLine(stringResource(R.string.cart_tax, formatPercent(taxPercent)), PhoneCurrency.format(tax))
                CartLine(stringResource(R.string.cart_total), PhoneCurrency.format(cart.totalCents), bold = true)
            }
        }
    }
}

@Composable
private fun CartLine(label: String, amount: String, bold: Boolean = false) {
    val weight = if (bold) FontWeight.Bold else null
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = weight, modifier = Modifier.weight(1f))
        Text(amount, style = MaterialTheme.typography.bodyLarge, fontWeight = weight)
    }
}

public data class PriceActions(
    val onChange: (PriceForm) -> Unit = {},
    val onNameDone: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onRemove: () -> Unit = {},
    val onCancel: () -> Unit = {},
)

/** Price for a checked item, or something added straight to the cart (M8). */
@Composable
public fun PriceDialog(form: PriceForm, units: List<UnitDef>, actions: PriceActions) {
    val adding = form.itemId == null
    val money = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    AlertDialog(
        onDismissRequest = actions.onCancel,
        title = { Text(if (adding) stringResource(R.string.cart_add_title) else stringResource(R.string.cart_price_title, form.name)) },
        text = {
            // Scrolls on short screens or large fonts, so nothing is squeezed below 48dp.
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (adding) {
                    OutlinedTextField(
                        value = form.name,
                        onValueChange = { actions.onChange(form.copy(name = it)) },
                        label = { Text(stringResource(R.string.cart_name)) },
                        isError = form.nameMissing,
                        supportingText = errorText(form.nameMissing, R.string.cart_name_missing),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { if (!it.isFocused && form.name.isNotBlank()) actions.onNameDone() },
                    )
                }
                ModeRow(PriceMode.TOTAL, R.string.cart_mode_total, form, actions)
                ModeRow(PriceMode.PER_UNIT, R.string.cart_mode_per_unit, form, actions)
                when (form.mode) {
                    PriceMode.TOTAL -> OutlinedTextField(
                        value = form.total,
                        onValueChange = { actions.onChange(form.copy(total = it)) },
                        label = { Text(stringResource(R.string.cart_total_price)) },
                        prefix = { Text(PhoneCurrency.symbol) },
                        isError = form.totalInvalid,
                        supportingText = errorText(form.totalInvalid, R.string.cart_price_invalid),
                        singleLine = true,
                        keyboardOptions = money,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    PriceMode.PER_UNIT -> {
                        OutlinedTextField(
                            value = form.unitPrice,
                            onValueChange = { actions.onChange(form.copy(unitPrice = it)) },
                            label = { Text(stringResource(R.string.cart_unit_price)) },
                            prefix = { Text(PhoneCurrency.symbol) },
                            isError = form.unitPriceInvalid,
                            supportingText = errorText(form.unitPriceInvalid, R.string.cart_price_invalid),
                            singleLine = true,
                            keyboardOptions = money,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        UnitMenu(
                            selectedId = form.unitId,
                            units = units,
                            onSelected = { id -> id?.let { actions.onChange(form.copy(unitId = it)) } },
                            allowNone = false,
                        )
                        OutlinedTextField(
                            value = form.amount,
                            onValueChange = { actions.onChange(form.copy(amount = it)) },
                            label = { Text(stringResource(R.string.cart_amount_bought)) },
                            isError = form.amountInvalid,
                            supportingText = errorText(form.amountInvalid, R.string.cart_amount_invalid),
                            singleLine = true,
                            keyboardOptions = money,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (form.hasPrice) {
                    TextButton(onClick = actions.onRemove, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.cart_remove_price))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = actions.onSave) { Text(stringResource(R.string.cart_save)) } },
        dismissButton = { TextButton(onClick = actions.onCancel) { Text(stringResource(R.string.pantry_cancel)) } },
    )
}

private fun errorText(show: Boolean, message: Int): (@Composable () -> Unit)? =
    if (show) {
        { Text(stringResource(message)) }
    } else {
        null
    }

@Composable
private fun ModeRow(mode: PriceMode, label: Int, form: PriceForm, actions: PriceActions) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = form.mode == mode, role = Role.RadioButton, onClick = { actions.onChange(form.copy(mode = mode)) }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = form.mode == mode, onClick = null)
        Text(stringResource(label), modifier = Modifier.padding(start = 12.dp))
    }
}

@Preview
@Composable
private fun CartBarPreview() {
    WellProvisionedTheme { CartBar(CartTotals(1307, 3, 1, 78, 1385), taxPercent = 6.0) }
}

@Preview
@Composable
private fun PriceDialogPreview() {
    WellProvisionedTheme {
        PriceDialog(PriceForm(itemId = "a", name = "Apples", mode = PriceMode.PER_UNIT, unitPrice = "3.49", amount = "1.6"), emptyList(), PriceActions())
    }
}
