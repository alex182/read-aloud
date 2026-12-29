package dev.readaloud.settings

import dev.readaloud.ui.voice.ActivationMode
import dev.readaloud.ui.voice.ButtonSide
import dev.readaloud.ui.voice.OcrModel
import dev.readaloud.ui.voice.ReadingColors
import dev.readaloud.ui.voice.VoiceSettings

/**
 * Every setting, grouped into sections of at most four, so each section keeps to five big
 * controls with Back. A setting is one button: its label says the current
 * value, and tapping it moves to the next value.
 */
object SettingsCatalog {
    class Item(
        val name: String,
        val hint: String,
        val value: (VoiceSettings) -> String,
        val next: (VoiceSettings) -> VoiceSettings
    ) {
        fun label(s: VoiceSettings) = "$name: ${value(s)}"
    }

    class Section(val name: String, val hint: String, val items: List<Item>)

    val speeds = listOf(0.75f to "Slow", 1.0f to "Normal", 1.25f to "Fast", 1.5f to "Faster", 2.0f to "Fastest")
    val buttonModes =
        listOf(
            ActivationMode.TAP to "Tap to use",
            ActivationMode.DOUBLE_TAP to "Double tap to use"
        )
    val buttonSides = ButtonSide.entries.map { it to it.title }
    val ocrModels = listOf(OcrModel.PADDLE, OcrModel.ML_KIT).map { it to it.title }
    val textSizes = listOf(1.0f to "Large", 1.3f to "Larger", 1.7f to "Largest")

    private fun <T> nameOf(list: List<Pair<T, String>>, v: T) =
        list.firstOrNull { it.first == v }?.second ?: list.first().second

    private fun <T> after(list: List<Pair<T, String>>, v: T): T =
        list[(list.indexOfFirst { it.first == v } + 1).mod(list.size)].first

    /**
     * Two on/off settings in one button, so a section keeps to three buttons. [names] are for
     * both on, first only, second only, both off; taps go through them in that order.
     */
    private fun switches(
        name: String,
        hint: String,
        names: List<String>,
        get: (VoiceSettings) -> Pair<Boolean, Boolean>,
        set: (VoiceSettings, Boolean, Boolean) -> VoiceSettings
    ): Item {
        val states = listOf(true to true, true to false, false to true, false to false)
        return Item(
            name,
            hint,
            { names[states.indexOf(get(it))] },
            {
                val (a, b) = states[(states.indexOf(get(it)) + 1) % states.size]
                set(it, a, b)
            }
        )
    }

    /** What can be heard first on a nutrition label, most asked for first. */
    val nutrients =
        listOf(
            "Calories", "Sodium", "Total Carbohydrate", "Added Sugars", "Total Sugars", "Protein", "Saturated Fat",
            "Total Fat", "Dietary Fiber", "Cholesterol", "Potassium"
        )

    /** One of the three places to fill; taps skip what the other two already have. */
    private fun nutrient(place: Int, name: String) = Item(
        name,
        "Tap to choose what to hear ${listOf("first", "second", "third")[place]} on a nutrition label. " +
            "The rest of the label follows. None leaves the label in its printed order.",
        { it.nutrientsFirst[place].ifEmpty { "None" } },
        { s ->
            val taken = s.nutrientsFirst.filterIndexed { i, n -> i != place && n.isNotEmpty() }
            val choices = listOf("") + nutrients.filter { it !in taken }
            val next = choices[(choices.indexOf(s.nutrientsFirst[place]) + 1) % choices.size]
            s.copy(nutrientsFirst = s.nutrientsFirst.mapIndexed { i, n -> if (i == place) next else n })
        }
    )

    val sections =
        listOf(
            Section(
                "Voice and text",
                "How fast I speak, and how the text I read looks.",
                listOf(
                    Item(
                        "Speaking speed",
                        "Tap to change how fast I speak: slow, normal, fast, faster or fastest.",
                        { nameOf(speeds, it.speechRate) },
                        { it.copy(speechRate = after(speeds, it.speechRate)) }
                    ),
                    Item(
                        "Text size",
                        "Tap to change the size of the text shown while reading: large, larger or largest.",
                        { nameOf(textSizes, it.textScale) },
                        { it.copy(textScale = after(textSizes, it.textScale)) }
                    ),
                    Item(
                        "Text colors",
                        "Tap to switch the text shown while reading between white and yellow, on black.",
                        {
                            when (it.readingColors) {
                                ReadingColors.WHITE_ON_BLACK -> "White on black"
                                ReadingColors.YELLOW_ON_BLACK -> "Yellow on black"
                            }
                        },
                        {
                            it.copy(
                                readingColors =
                                    if (it.readingColors == ReadingColors.WHITE_ON_BLACK) {
                                        ReadingColors.YELLOW_ON_BLACK
                                    } else {
                                        ReadingColors.WHITE_ON_BLACK
                                    }
                            )
                        }
                    )
                )
            ),
            Section(
                "Buttons and keys",
                "How buttons, volume keys and the headset button work, the vibrations and sounds they make, " +
                    "and the button over other apps.",
                listOf(
                    Item(
                        "Buttons",
                        "Tap to switch between: tap a button to use it; " +
                            "or touch a button to hear it and double tap to use it.",
                        { nameOf(buttonModes, it.activationMode) },
                        { it.copy(activationMode = after(buttonModes, it.activationMode)) }
                    ),
                    switches(
                        "Feedback",
                        "Tap to choose what happens as you move around the app: vibration and sounds, " +
                            "vibration only, sounds only, or neither. Sounds are beeps, and my voice saying " +
                            "the names of screens " +
                            "and buttons. Text you scan is still read aloud.",
                        listOf("Vibration and sounds", "Vibration only", "Sounds only", "Off"),
                        { it.haptics to it.earcons },
                        { s, a, b -> s.copy(haptics = a, earcons = b) }
                    ),
                    switches(
                        "Keys",
                        "While I am reading, Volume Down pauses and Volume Up repeats the sentence. " +
                            "Hold a volume key to change the volume. The headset button pauses and plays. " +
                            "Tap to choose: volume keys and headset, volume keys only, headset only, or neither.",
                        listOf("Volume and headset", "Volume keys only", "Headset only", "Off"),
                        { it.volumeKeys to it.headsetButton },
                        { s, a, b -> s.copy(volumeKeys = a, headsetButton = b) }
                    ),
                    Item(
                        "Floating button",
                        "The button over other apps that reads selected text, or the screen. Tap to choose: my own, " +
                            "on the right or the left side; or Android's, which you can hold and drag. " +
                            "It shows once Read my screen is turned on, under Read a photo, Other apps. " +
                            "If you use mine, turn off the Read my screen shortcut there, or you will see both.",
                        { nameOf(buttonSides, it.buttonSide) },
                        { it.copy(buttonSide = after(buttonSides, it.buttonSide)) }
                    )
                )
            ),
            Section(
                "Camera",
                "How pictures are turned into text, help with aiming, when the camera reads, and barcodes and dates.",
                listOf(
                    Item(
                        "Text reader",
                        "Tap to choose which model I start with to turn pictures into text. " +
                            "Paddle makes fewer mistakes with small print " +
                            "and dim light. ML Kit is Google's. " +
                            "You can also swap them while reading.",
                        { nameOf(ocrModels, it.ocrModel) },
                        { it.copy(ocrModel = after(ocrModels, it.ocrModel)) }
                    ),
                    switches(
                        "Aiming help",
                        "Tap to choose how I help you aim the camera: voice, like Move up or Move closer; a beep " +
                            "that gets higher the more text the camera sees; both; or neither. " +
                            "The beep also needs sounds turned on in Feedback.",
                        listOf("Voice and beep", "Voice only", "Beep only", "Off"),
                        { it.aimingHelp to it.aimingBeeps },
                        { s, a, b -> s.copy(aimingHelp = a, aimingBeeps = b) }
                    ),
                    Item(
                        "Camera reads",
                        "Tap to choose when the camera reads: when you tap; by itself, once the text is in view " +
                            "and still; or live, where I read what the camera sees as you move it. " +
                            "With live, you can still tap to read small print or a whole label.",
                        {
                            when {
                                it.liveReading -> "Live"
                                it.autoCapture -> "By itself"
                                else -> "When I tap"
                            }
                        },
                        {
                            when {
                                it.liveReading -> it.copy(liveReading = false, autoCapture = false)
                                it.autoCapture -> it.copy(liveReading = true, autoCapture = false)
                                else -> it.copy(autoCapture = true)
                            }
                        }
                    ),
                    switches(
                        "Notice",
                        "Tap to choose what I tell you about when the camera sees it: barcodes, where I say what the " +
                            "product is; expiry dates, like best by or use by; both; or neither. " +
                            "Barcodes are the only thing that uses the internet: the number is sent to " +
                            "Open Food Facts, a public product list.",
                        listOf("Barcodes and dates", "Barcodes", "Expiry dates", "Nothing"),
                        { it.barcodes to it.expiryDates },
                        { s, a, b -> s.copy(barcodes = a, expiryDates = b) }
                    )
                )
            ),
            Section(
                "Food and medicine",
                "Choose what to hear first on nutrition labels and medicine labels.",
                listOf(
                    nutrient(0, "First"),
                    nutrient(1, "Second"),
                    nutrient(2, "Third"),
                    Item(
                        "Medicine",
                        "Tap to choose how I read medicine labels: important parts first, which are the medicine, " +
                            "the directions, refills and expiry; or in the printed order. I read the whole label " +
                            "either way.",
                        { if (it.medicineFirst) "Important first" else "As printed" },
                        { it.copy(medicineFirst = !it.medicineFirst) }
                    )
                )
            )
        )
}
