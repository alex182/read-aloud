package dev.readaloud.settings

import dev.readaloud.ui.voice.VoiceSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsCatalogTest {
    private val items = SettingsCatalog.sections.flatMap { it.items }

    @Test
    fun atMostThreeSettingsPerSection() {
        assertTrue(SettingsCatalog.sections.size <= 3)
        assertTrue(SettingsCatalog.sections.all { it.items.size <= 3 })
    }

    @Test
    fun everySettingChangesItsValueAndCyclesBack() {
        for (item in items) {
            var s = VoiceSettings()
            val first = item.label(s)
            val seen = mutableListOf(first)
            repeat(10) {
                s = item.next(s)
                if (item.label(s) == first) return@repeat
                seen += item.label(s)
            }
            assertTrue("${item.name} never changes", seen.size > 1)
            assertNotEquals(first, item.label(item.next(VoiceSettings())))
        }
    }

    @Test
    fun speedCycle() {
        val speed = items.first { it.name == "Speaking speed" }
        var s = VoiceSettings()
        val labels = (1..5).map {
            s = speed.next(s)
            speed.value(s)
        }
        assertEquals(listOf("Fast", "Faster", "Fastest", "Slow", "Normal"), labels)
    }

    @Test
    fun keysCycleThroughEveryCombination() {
        val keys = items.first { it.name == "Keys" }
        var s = VoiceSettings()
        val seen = (1..4).map {
            s = keys.next(s)
            Triple(keys.value(s), s.volumeKeys, s.headsetButton)
        }
        assertEquals(
            listOf(
                Triple("Volume keys only", true, false),
                Triple("Headset only", false, true),
                Triple("Off", false, false),
                Triple("Volume and headset", true, true)
            ),
            seen
        )
    }

    @Test
    fun aimingBeepSaysWhenFeedbackSilencesIt() {
        val beep = items.first { it.name == "Aiming beep" }
        assertEquals("On", beep.value(VoiceSettings(aimingBeeps = true)))
        assertEquals(
            "On, but sounds are off in Feedback",
            beep.value(VoiceSettings(aimingBeeps = true, earcons = false))
        )
    }

    @Test
    fun labelsAreUnique() {
        val names = items.map { it.name } + SettingsCatalog.sections.map { it.name }
        assertEquals(names.size, names.toSet().size)
    }
}
