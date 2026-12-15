package dev.readaloud.ocr

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import dev.readaloud.ui.voice.OcrModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Both OCR models: [default] is the one chosen in Settings, and a reading screen can [use] the other. */
class SelectedOcrEngine(context: Context, private val default: () -> OcrModel) : SwappableOcr {
    private val _model = MutableStateFlow(default())
    override val model: StateFlow<OcrModel> = _model.asStateFlow()
    private val mlKit by lazy { MlKitOcrEngine() }
    private val paddle by lazy { PaddleOcrEngine(context) }

    override fun use(model: OcrModel) {
        _model.value = model
    }

    override fun useDefault() = use(default())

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
