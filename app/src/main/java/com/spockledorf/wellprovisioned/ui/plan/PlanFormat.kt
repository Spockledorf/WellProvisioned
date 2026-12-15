package com.spockledorf.wellprovisioned.ui.plan

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@StringRes
internal fun MealSlot.labelRes(): Int = when (this) {
    MealSlot.BREAKFAST -> R.string.slot_breakfast
    MealSlot.LUNCH -> R.string.slot_lunch
    MealSlot.DINNER -> R.string.slot_dinner
    MealSlot.SNACK -> R.string.slot_snack
}

@Composable
@ReadOnlyComposable
internal fun slotName(slot: MealSlot): String = stringResource(slot.labelRes())

@Composable
@ReadOnlyComposable
private fun locale(): Locale = LocalConfiguration.current.locales[0]

/** A date in the user's locale from a skeleton such as "EEEEMMMd" (Monday, Dec 14). */
@Composable
@ReadOnlyComposable
internal fun formatDate(date: LocalDate, skeleton: String): String {
    val locale = locale()
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(date)
}

internal const val DAY_LONG = "EEEEMMMd"
internal const val DAY_SHORT = "EEEMMMd"
internal const val MONTH_DAY = "MMMd"

/** The text a filled slot shows. */
@Composable
@ReadOnlyComposable
internal fun contentText(content: SlotContent): String = when (content) {
    is SlotContent.Recipe -> content.servings?.let { pluralStringResource(R.plurals.plan_recipe_servings, it, content.name, it) } ?: content.name
    SlotContent.MissingRecipe -> stringResource(R.string.plan_missing_recipe)
    is SlotContent.Note -> content.text
    is SlotContent.Leftovers -> content.fromName?.let { stringResource(R.string.plan_leftovers_from, it) }
        ?: stringResource(R.string.plan_leftovers)
    is SlotContent.EatOut -> content.text?.let { stringResource(R.string.plan_eat_out_detail, it) }
        ?: stringResource(R.string.plan_eat_out)
}
