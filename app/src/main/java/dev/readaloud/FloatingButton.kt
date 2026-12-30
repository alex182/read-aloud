package dev.readaloud

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import dev.readaloud.ui.voice.ButtonSide

/**
 * The app's own button over other apps, on the side the user chose. Android's button does the
 * same, but only Android can place it. [context] is the accessibility service, which may do this
 * without another permission.
 */
class FloatingButton(
    private val context: Context,
    private val vibrate: () -> Boolean,
    private val onPress: () -> Unit
) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private var view: View? = null
    private var side: ButtonSide? = null

    /** Shows it on [side]; not at all for null and [ButtonSide.ANDROID]. */
    @SuppressLint("RtlHardcoded")
    fun show(side: ButtonSide?) {
        val wanted = side.takeIf { it != ButtonSide.ANDROID }
        if (wanted == this.side) return
        view?.let(windows::removeView)
        view = null
        this.side = wanted
        if (wanted == null) return
        val size = (SIZE_DP * context.resources.displayMetrics.density).toInt()
        val place = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Never takes the focus: that would undo the selection it is there to read.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        // Halfway down: above the keyboard.
        place.gravity = Gravity.CENTER_VERTICAL or if (wanted == ButtonSide.LEFT) Gravity.LEFT else Gravity.RIGHT
        view = button().also { windows.addView(it, place) }
    }

    private fun button() = ImageView(context).apply {
        setImageResource(R.drawable.ic_launcher_foreground)
        setBackgroundResource(R.drawable.floating_button)
        contentDescription = context.getString(R.string.read_screen)
        setOnClickListener {
            if (vibrate()) it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onPress()
        }
    }

    private companion object {
        const val SIZE_DP = 72
    }
}
