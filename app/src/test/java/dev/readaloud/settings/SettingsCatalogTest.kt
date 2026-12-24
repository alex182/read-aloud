package dev.readaloud.settings

import dev.readaloud.ui.voice.VoiceSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsCatalogTest {
    private val items = SettingsCatalog.sections.flatMap { it.items }

    @Test
    fun atMostFourSettingsPerSection() {
        assertTrue(SettingsCatalog.sections.size <= 4)
        assertTrue(SettingsCatalog.sections.all { it.items.size <= 4 })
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
    fun textReaderSwitchesBetweenModels() {
        val reader = items.first { it.name == "Text reader" }
        val other = reader.next(VoiceSettings())
        assertEquals(listOf("Paddle", "ML Kit"), listOf(reader.value(VoiceSettings()), reader.value(other)))
        assertEquals(VoiceSettings(), reader.next(other))
    }

    @Test
    fun cameraReadsOneWayAtATime() {
        val reads = items.first { it.name == "Camera reads" }
        var s = VoiceSettings()
        val seen = (1..3).map {
            s = reads.next(s)
            Triple(reads.value(s), s.autoCapture, s.liveReading)
        }
        assertEquals(
            listOf(Triple("By itself", true, false), Triple("Live", false, true), Triple("When I tap", false, false)),
            seen
        )
    }

    @Test
    fun nutrientPlacesNeverRepeatAChoice() {
        val (first, second) = SettingsCatalog.sections.first { it.name == "Food and medicine" }.items
        var s = first.next(VoiceSettings())
        assertEquals("First: Calories", first.label(s))
        s = second.next(s)
        assertEquals(listOf("Calories", "Sodium", ""), s.nutrientsFirst)
        repeat(SettingsCatalog.nutrients.size) {
            s = first.next(s)
            assertNotEquals("Sodium", s.nutrientsFirst[0])
        }
        val known = dev.readaloud.ocr.Nutrients.all.map { it.name } + "Calories"
        assertTrue(known.containsAll(SettingsCatalog.nutrients))
    }

    @Test
    fun labelsAreUnique() {
        val names = items.map { it.name } + SettingsCatalog.sections.map { it.name }
        assertEquals(names.size, names.toSet().size)
    }
}
