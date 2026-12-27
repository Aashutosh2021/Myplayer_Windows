package android.widget

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class Toast(private val context: Context?, private val message: String = "") {
    companion object {
        const val LENGTH_SHORT = 0
        const val LENGTH_LONG = 1

        var activeToast by mutableStateOf<Pair<Long, String>?>(null)
            private set

        fun dismiss() {
            activeToast = null
        }

        @JvmStatic
        fun makeText(context: Context?, text: CharSequence, duration: Int): Toast {
            val msg = text.toString()
            println("[Toast] $msg")
            return Toast(context, msg)
        }
    }

    fun show() {
        if (message.isNotEmpty()) {
            activeToast = System.nanoTime() to message
        }
    }
}
