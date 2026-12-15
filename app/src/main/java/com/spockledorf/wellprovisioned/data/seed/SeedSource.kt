package com.spockledorf.wellprovisioned.data.seed

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject

/** Reads the seed JSON files (the repo's seed/ folder, packaged as app assets). */
public fun interface SeedSource {
    /** The file's text, or null if it cannot be read. */
    public fun read(fileName: String): String?

    public companion object {
        public const val REFERENCE_DATA: String = "reference_data.json"
        public const val SAMPLE_RECIPES: String = "sample_recipes.json"
        public const val SAMPLE_WEEK: String = "sample_week.json"
    }
}

public class AssetSeedSource @Inject constructor(
    @ApplicationContext private val context: Context,
) : SeedSource {
    override fun read(fileName: String): String? = try {
        context.assets.open(fileName).bufferedReader().use { it.readText() }
    } catch (e: IOException) {
        null
    }
}
