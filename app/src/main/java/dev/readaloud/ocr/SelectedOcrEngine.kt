package dev.readaloud.ocr

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import dev.readaloud.ui.voice.OcrModel
import dev.readaloud.ui.voice.VoiceSettings
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Both OCR models, starting with the one chosen in Settings; a reading screen can [use] the other. */
class SelectedOcrEngine(context: Context, private val settings: () -> VoiceSettings) : SwappableOcr {
    private val choices = {
        val s = settings()
        LabelChoices(
            s.nutrientsFirst.filter { it.isNotEmpty() },
            s.medicineFirst,
            if (s.expiryDates) LocalDate.now() else null
        )
    }
    private val _model = MutableStateFlow(settings().ocrModel)
    override val model: StateFlow<OcrModel> = _model.asStateFlow()
    private val mlKit by lazy { MlKitOcrEngine(choices) }
    private val paddle by lazy { PaddleOcrEngine(context, choices) }

    override fun use(model: OcrModel) {
        _model.value = model
    }

    override fun useDefault() = use(settings().ocrModel)

    override suspend fun recognize(bitmap: Bitmap): OcrResult {
        if (model.value == OcrModel.ML_KIT) return mlKit.recognize(bitmap)
        return orNull { paddle.recognize(bitmap) } ?: mlKit.recognize(bitmap)
    }

    override suspend fun prepare() {
        if (model.value == OcrModel.PADDLE) orNull { paddle.prepare() }
    }

    /** A model that can't load or run must not leave the user with nothing: ML Kit takes over. */
    private suspend fun <T : Any> orNull(run: suspend () -> T): T? = try {
        run()
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        Log.e("ReadAloud.OCR", "PaddleOCR failed; using ML Kit", t)
        null
    }
}
