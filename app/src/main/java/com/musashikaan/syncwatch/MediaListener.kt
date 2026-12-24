package com.musashikaan.syncwatch

import android.service.notification.NotificationListenerService

// Bos servis: sadece Android'in bize "medya oturumlarini gorme" iznini vermesi icin var.
// Bildirim iceriklerine hic bakilmaz.
class MediaListener : NotificationListenerService()
