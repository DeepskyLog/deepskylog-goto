package be.deepskylog.telescope

import be.deepskylog.telescope.astro.Epoch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GotoTargetTest {
    @Test
    fun readsTheParametersOfTheLink() {
        val target = GotoTarget.fromParameters("M 31", "10.68458", "41.26875", "J2000")!!
        assertEquals("M 31", target.name)
        assertEquals(10.68458, target.position.ra, 1e-9)
        assertEquals(Epoch.J2000, target.epoch)
        assertEquals(Epoch.DATE, GotoTarget.fromParameters("Jupiter", "100", "20", "date")!!.epoch)
    }

    @Test
    fun refusesAMissingOrImpossiblePosition() {
        assertNull(GotoTarget.fromParameters("M 31", null, "41", null))
        assertNull(GotoTarget.fromParameters("M 31", "10", "91", null))
        assertNull(GotoTarget.fromParameters("M 31", "abc", "41", null))
    }
}
