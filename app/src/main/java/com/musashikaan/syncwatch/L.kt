package com.musashikaan.syncwatch

import java.util.Locale

// Basit iki dilli metinler: cihaz dili Turkce ise Turkce, degilse Ingilizce
object L {
    val tr: Boolean get() = Locale.getDefault().language == "tr"
    fun t(tr: String, en: String) = if (this.tr) tr else en
}
