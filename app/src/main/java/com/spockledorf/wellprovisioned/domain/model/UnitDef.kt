package com.spockledorf.wellprovisioned.domain.model

/**
 * A unit of measure, as defined in the reference data.
 *
 * @property toBase factor to the base unit: milliliters for VOLUME, grams for WEIGHT. Null for
 *   COUNT and SIZE.
 * @property abbr short label shown with amounts. Blank for "each", which means a plain count.
 */
public data class UnitDef(
    val id: String,
    val singular: String,
    val plural: String,
    val abbr: String,
    val dimension: Dimension,
    val toBase: Double? = null,
    val system: UnitSystem? = null,
    val isBuiltIn: Boolean = false,
) {
    /** True for "each" and similar: the amount is a plain count ("2 eggs"). */
    public val isPlainCount: Boolean get() = abbr.isBlank()

    /** True when the unit can be converted to its base unit (VOLUME or WEIGHT with a factor). */
    public val isConvertible: Boolean
        get() = (dimension == Dimension.VOLUME || dimension == Dimension.WEIGHT) &&
            toBase != null && toBase > 0.0 && toBase.isFinite()

    public val isMetric: Boolean get() = system == UnitSystem.METRIC
}
