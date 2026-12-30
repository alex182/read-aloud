package dev.readaloud.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.readaloud.ui.voice.ActivationMode
import dev.readaloud.ui.voice.ButtonSide
import dev.readaloud.ui.voice.MagnifierColors
import dev.readaloud.ui.voice.OcrModel
import dev.readaloud.ui.voice.ReadingColors
import dev.readaloud.ui.voice.VoiceSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.store: DataStore<Preferences> by preferencesDataStore("settings")

/** Saves [VoiceSettings] on the phone (DataStore). Unknown or missing values fall back to defaults. */
class SettingsRepository(context: Context) {
    private val store = context.applicationContext.store

    private object K {
        val speech = booleanPreferencesKey("speech")
        val rate = floatPreferencesKey("speech_rate")
        val textScale = floatPreferencesKey("text_scale")
        val colors = stringPreferencesKey("reading_colors")
        val mode = stringPreferencesKey("activation_mode")
        val haptics = booleanPreferencesKey("haptics")
        val earcons = booleanPreferencesKey("earcons")
        val volumeKeys = booleanPreferencesKey("volume_keys")
        val headsetButton = booleanPreferencesKey("headset_button")
        val buttonSide = stringPreferencesKey("button_side")
        val aimingHelp = booleanPreferencesKey("aiming_help")
        val aimingBeeps = booleanPreferencesKey("aiming_beeps")
        val nutrientsFirst = stringPreferencesKey("nutrients_first")
        val ocrModel = stringPreferencesKey("ocr_model")
        val autoCapture = booleanPreferencesKey("auto_capture")
        val liveReading = booleanPreferencesKey("live_reading")
        val barcodes = booleanPreferencesKey("barcodes")
        val expiryDates = booleanPreferencesKey("expiry_dates")
        val medicineFirst = booleanPreferencesKey("medicine_first")
        val magnifierZoom = floatPreferencesKey("magnifier_zoom")
        val magnifierColors = stringPreferencesKey("magnifier_colors")
    }

    val settings: Flow<VoiceSettings> =
        store.data.map { p ->
            val d = VoiceSettings()
            VoiceSettings(
                speech = p[K.speech] ?: d.speech,
                speechRate = p[K.rate] ?: d.speechRate,
                textScale = p[K.textScale] ?: d.textScale,
                readingColors =
                    p[K.colors]?.let { v -> ReadingColors.entries.firstOrNull { it.name == v } } ?: d.readingColors,
                activationMode =
                    p[K.mode]?.let { v -> ActivationMode.entries.firstOrNull { it.name == v } } ?: d.activationMode,
                haptics = p[K.haptics] ?: d.haptics,
                earcons = p[K.earcons] ?: d.earcons,
                volumeKeys = p[K.volumeKeys] ?: d.volumeKeys,
                headsetButton = p[K.headsetButton] ?: d.headsetButton,
                buttonSide =
                    p[K.buttonSide]?.let { v -> ButtonSide.entries.firstOrNull { it.name == v } } ?: d.buttonSide,
                aimingHelp = p[K.aimingHelp] ?: d.aimingHelp,
                aimingBeeps = p[K.aimingBeeps] ?: d.aimingBeeps,
                nutrientsFirst = p[K.nutrientsFirst]?.split("|")?.takeIf { it.size == 3 } ?: d.nutrientsFirst,
                ocrModel = p[K.ocrModel]?.let { v -> OcrModel.entries.firstOrNull { it.name == v } } ?: d.ocrModel,
                autoCapture = p[K.autoCapture] ?: d.autoCapture,
                liveReading = p[K.liveReading] ?: d.liveReading,
                barcodes = p[K.barcodes] ?: d.barcodes,
                expiryDates = p[K.expiryDates] ?: d.expiryDates,
                medicineFirst = p[K.medicineFirst] ?: d.medicineFirst,
                magnifierZoom = p[K.magnifierZoom] ?: d.magnifierZoom,
                magnifierColors =
                    p[K.magnifierColors]?.let { v -> MagnifierColors.entries.firstOrNull { it.name == v } }
                        ?: d.magnifierColors
            )
        }

    suspend fun save(s: VoiceSettings) {
        store.edit { p ->
            p[K.speech] = s.speech
            p[K.rate] = s.speechRate
            p[K.textScale] = s.textScale
            p[K.colors] = s.readingColors.name
            p[K.mode] = s.activationMode.name
            p[K.haptics] = s.haptics
            p[K.earcons] = s.earcons
            p[K.volumeKeys] = s.volumeKeys
            p[K.headsetButton] = s.headsetButton
            p[K.buttonSide] = s.buttonSide.name
            p[K.aimingHelp] = s.aimingHelp
            p[K.aimingBeeps] = s.aimingBeeps
            p[K.nutrientsFirst] = s.nutrientsFirst.joinToString("|")
            p[K.ocrModel] = s.ocrModel.name
            p[K.autoCapture] = s.autoCapture
            p[K.liveReading] = s.liveReading
            p[K.barcodes] = s.barcodes
            p[K.expiryDates] = s.expiryDates
            p[K.medicineFirst] = s.medicineFirst
            p[K.magnifierZoom] = s.magnifierZoom
            p[K.magnifierColors] = s.magnifierColors.name
        }
    }
}
