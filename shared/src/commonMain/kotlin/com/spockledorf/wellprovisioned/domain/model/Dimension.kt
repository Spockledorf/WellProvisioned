package com.spockledorf.wellprovisioned.domain.model

/**
 * What a unit measures. VOLUME and WEIGHT convert within themselves (via ml and g) and never
 * into each other. COUNT units (clove, can) and SIZE units (small, large) combine only with the
 * identical unit.
 */
public enum class Dimension { VOLUME, WEIGHT, COUNT, SIZE }

/** Measuring system of a VOLUME or WEIGHT unit. COUNT and SIZE units have none. */
public enum class UnitSystem { US, METRIC }
