package com.musashikaan.syncwatch

import android.app.Activity

// Play Store surumu: guncellemeleri Google Play kendisi otomatik indirip kurar.
// (Play kurallari uygulamanin kendini baska yoldan guncellemesini yasakliyor.)
object Updater {
    fun check(activity: Activity) {}
    fun stop(activity: Activity) {}
}
