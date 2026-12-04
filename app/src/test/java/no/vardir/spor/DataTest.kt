package no.vardir.spor

import org.junit.Assert.*
import org.junit.Test

class DataTest {
    @Test fun lifecycleRequiresExplicitResume() {
        assertTrue(Status.ACTIVE.permits(Status.PAUSED))
        assertTrue(Status.PAUSED.permits(Status.ACTIVE))
        assertFalse(Status.ACTIVE.permits(Status.ARCHIVED))
        assertFalse(Status.ARCHIVED.permits(Status.ACTIVE))
        assertTrue(Status.COMPLETED.permits(Status.ARCHIVED))
        assertTrue(Status.ARCHIVED.permits(Status.COMPLETED))
    }

    @Test fun annotationCoordinatesUseNormalizedImageSpace() {
        val marker = Marker(stepId = "step", number = 1, x = 0.25f, y = 0.75f)
        assertEquals(0.25f, marker.x, 0f)
        assertThrows(IllegalArgumentException::class.java) {
            Marker(stepId = "step", number = 1, x = -0.1f, y = 0.5f)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Marker(stepId = "step", number = 1, x = Float.NaN, y = 0.5f)
        }
    }
}
