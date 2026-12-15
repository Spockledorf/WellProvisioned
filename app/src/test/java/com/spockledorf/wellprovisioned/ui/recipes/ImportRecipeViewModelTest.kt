package com.spockledorf.wellprovisioned.ui.recipes

import org.junit.Assert.assertEquals
import org.junit.Test

class ImportRecipeViewModelTest {

    @Test
    fun aSharedLinkFillsTheLinkField() {
        assertEquals(ImportUiState(link = "https://example.com/stew"), ImportRecipeViewModel.initial("https://example.com/stew"))
        assertEquals(
            ImportUiState(link = "https://example.com/stew"),
            ImportRecipeViewModel.initial("Best stew ever\nhttps://example.com/stew"),
        )
    }

    @Test
    fun sharedRecipeTextFillsTheTextBox() {
        val text = "Stew\nIngredients\n1 lb beef\nSteps\nSimmer."
        assertEquals(ImportUiState(text = text), ImportRecipeViewModel.initial(text))
        assertEquals(ImportUiState(), ImportRecipeViewModel.initial(""))
    }
}
