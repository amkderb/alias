package com.ace.alias

import android.media.AudioManager
import android.media.ToneGenerator

object Sfx {
    private var tg: ToneGenerator? = null
    var enabled: Boolean = true

    private fun gen(): ToneGenerator? {
        if (tg == null) {
            try {
                tg = ToneGenerator(AudioManager.STREAM_MUSIC, 55)
            } catch (e: Exception) {
                tg = null
            }
        }
        return tg
    }

    fun click() {
        if (!enabled) return
        try { gen()?.startTone(ToneGenerator.TONE_PROP_ACK, 25) } catch (e: Exception) { }
    }

    fun beep() {
        if (!enabled) return
        try { gen()?.startTone(ToneGenerator.TONE_PROP_BEEP, 60) } catch (e: Exception) { }
    }

    fun error() {
        if (!enabled) return
        try { gen()?.startTone(ToneGenerator.TONE_PROP_NACK, 160) } catch (e: Exception) { }
    }

    fun receive() {
        if (!enabled) return
        try { gen()?.startTone(ToneGenerator.TONE_PROP_BEEP2, 70) } catch (e: Exception) { }
    }
}
