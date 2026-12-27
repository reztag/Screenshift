package dev.rez.screenshift

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test

class ReviewSwipeTest {
    @Test fun smallAndDownwardDragsDoNothing() {
        assertNull(reviewAction(Offset(-58f, 0f), 58f))
        assertNull(reviewAction(Offset(12f, -15f), 58f))
        assertNull(reviewAction(Offset(-65f, 90f), 58f))
    }

    @Test fun dominantAxisDeterminesAction() {
        assertEquals(ReviewSwipe.Up, reviewAction(Offset(-60f, -75f), 58f))
        assertEquals(ReviewSwipe.Left, reviewAction(Offset(-80f, -75f), 58f))
        assertEquals(ReviewSwipe.Right, reviewAction(Offset(80f, 75f), 58f))
    }
}
