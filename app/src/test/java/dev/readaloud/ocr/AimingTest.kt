package dev.readaloud.ocr

import org.junit.Assert.assertEquals
import org.junit.Test

class AimingTest {
    private val w = 720
    private val h = 1280

    private fun box(l: Int, t: Int, r: Int, lineH: Int = 40) = Box(l, t, r, t + lineH)

    @Test
    fun advice() {
        fun a(vararg b: Box) = AimingAdvisor.advise(w, h, b.toList())
        assertEquals(Advice.NO_TEXT, a())
        assertEquals(Advice.GOOD, a(box(100, 400, 600), box(100, 460, 600)))
        assertEquals(Advice.MOVE_CLOSER, a(box(300, 600, 400, lineH = 12)))
        assertEquals(Advice.MOVE_UP, a(box(100, 5, 600), box(100, 60, 600)))
        assertEquals(Advice.MOVE_DOWN, a(box(100, 1230, 600)))
        assertEquals(Advice.MOVE_LEFT, a(box(0, 500, 400)))
        assertEquals(Advice.MOVE_RIGHT, a(box(300, 500, 719)))
        // Big text running off both sides: too close.
        assertEquals(Advice.MOVE_AWAY, a(box(0, 500, 720, lineH = 200)))
        // A full page of small text touching both sides is fine: it's just a wide page.
        assertEquals(Advice.GOOD, a(box(0, 500, 720, lineH = 40)))
    }

    @Test
    fun coachDebouncesRepeatsAndWaitsForSilence() {
        val said = mutableListOf<String>()
        var speaking = false
        var steady = 0
        val coach = AimingCoach({ said += it }, { speaking }, { steady++ })
        coach.onFrame(Advice.MOVE_UP, 0)
        assertEquals(emptyList<String>(), said) // one frame is not enough
        coach.onFrame(Advice.MOVE_UP, 300)
        assertEquals(listOf("Move up"), said)
        coach.onFrame(Advice.MOVE_UP, 600)
        assertEquals(1, said.size) // no repeat yet
        coach.onFrame(Advice.MOVE_UP, 4_400)
        assertEquals(2, said.size) // repeated after 4 s
        speaking = true
        coach.onFrame(Advice.GOOD, 4_700)
        coach.onFrame(Advice.GOOD, 5_000)
        assertEquals(2, said.size) // something else is being said
        speaking = false
        coach.onFrame(Advice.GOOD, 5_300)
        assertEquals("Good. Hold still and tap to read", said.last())
        coach.onFrame(Advice.GOOD, 6_600)
        assertEquals(1, steady) // steady for 1.6 s
        coach.onFrame(Advice.GOOD, 12_000)
        assertEquals(3, said.size) // "Good" isn't repeated
        assertEquals(1, steady)
    }
}
