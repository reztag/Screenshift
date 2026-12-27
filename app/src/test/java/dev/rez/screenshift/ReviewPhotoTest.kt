package dev.rez.screenshift

import org.junit.Assert.assertEquals
import org.junit.Test

class ReviewPhotoTest {
    @Test fun fittedImagesStayCentered() {
        assertEquals(0f, panLimit(120f, 300f, 1f), .001f)
        assertEquals(0f, panLimit(300f, 300f, 1f), .001f)
    }

    @Test fun zoomCanReachBothEdgesWithoutBlankSpace() {
        assertEquals(150f, panLimit(300f, 300f, 2f), .001f)
        assertEquals(10f, panLimit(80f, 300f, 4f), .001f)
    }
}
