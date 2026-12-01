// MixerLabels.kt

package com.example.myplayer.myplayerfx.mixer

/** Passes through native effect labels directly without requiring localized string resource lookups. */
object MixerLabels {
    fun label(text: String): String = text
}
