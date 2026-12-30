package com.sleetweather.app.wear

import androidx.compose.foundation.ScrollState
import com.sleetweather.app.cards.BoardCard
import com.sleetweather.app.cards.CardBoard
import com.sleetweather.app.cards.inRows
import com.sleetweather.core.model.CardLayout
import com.sleetweather.core.model.CardSize
import com.sleetweather.core.model.PageCard
import com.sleetweather.core.model.WearForm
import org.junit.Assert.assertEquals
import org.junit.Test

class SentencePlaceTest {
    /** A page beside is drawn before its cards are measured, and nothing draws the sentence again after that. */
    @Test
    fun theSentenceIsInItsPlaceBeforeTheCardIsMeasured() {
        val board = CardBoard(CardLayout().cards.inRows(), ScrollState(0))
        fun place(form: WearForm, size: CardSize) = sentenceAbove(form, BoardCard(PageCard.WEAR, size, board), 2.75f)
        for (size in listOf(CardSize.TALL, CardSize.LARGE)) assertEquals("$size", 1f, place(WearForm.CLOTHES, size))
        for (size in listOf(CardSize.SMALL, CardSize.WIDE)) assertEquals("$size", 0f, place(WearForm.CLOTHES, size))
        assertEquals(1f, place(WearForm.ICONS, CardSize.TALL))
        assertEquals(0f, place(WearForm.ICONS, CardSize.LARGE))
    }
}
