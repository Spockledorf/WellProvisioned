package com.spockledorf.wellprovisioned.data.importer

import com.spockledorf.wellprovisioned.domain.importer.JsonLdRecipeParser
import com.spockledorf.wellprovisioned.domain.importer.RecipeTextParser
import com.spockledorf.wellprovisioned.domain.recipes.RecipeForm
import com.spockledorf.wellprovisioned.domain.repository.ReferenceDataRepository
import javax.inject.Inject
import javax.inject.Singleton

public sealed interface ImportResult {
    public data object Ready : ImportResult
    public data object NothingFound : ImportResult
    public data object NotALink : ImportResult
    public data object NoConnection : ImportResult
    public data object Failed : ImportResult
}

/**
 * Turns pasted text (offline) or a link (one request) into a recipe draft, which the editor then
 * opens for review with [takeDraft]. Nothing is saved until the user saves it there.
 */
@Singleton
public class RecipeImporter @Inject constructor(
    private val referenceData: ReferenceDataRepository,
    private val fetcher: RecipeFetcher,
) {
    private var draft: RecipeForm? = null

    public suspend fun fromText(text: String): ImportResult {
        val form = RecipeTextParser(referenceData.unitCatalog()).parse(text)
        return offer(form)
    }

    public suspend fun fromLink(link: String): ImportResult =
        when (val page = fetcher.fetch(link)) {
            FetchResult.NotALink -> ImportResult.NotALink
            FetchResult.NoConnection -> ImportResult.NoConnection
            FetchResult.Failed -> ImportResult.Failed
            is FetchResult.Page -> {
                val form = JsonLdRecipeParser(referenceData.unitCatalog()).parse(page.html, sourceUrl = link.trim())
                if (form == null) ImportResult.NothingFound else offer(form)
            }
        }

    /** The draft waiting for the editor, once. */
    public fun takeDraft(): RecipeForm? = draft.also { draft = null }

    private fun offer(form: RecipeForm): ImportResult {
        val hasSomething = form.name.isNotBlank() ||
            form.ingredients.any { !it.isBlank } ||
            form.directions.any { it.text.isNotBlank() }
        if (!hasSomething) return ImportResult.NothingFound
        draft = form
        return ImportResult.Ready
    }
}
