package com.musashikaan.syncwatch

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class SyncService : Service() {

    companion object {
        // Bilinen video uygulamalari (ad gostermek ve oncelik vermek icin)
        val VIDEO_APPS = mapOf(
            "com.netflix.mediaclient" to "Netflix",
            "com.google.android.youtube" to "YouTube",
            "com.amazon.avod.thirdpartyclient" to "Prime Video",
            "com.disney.disneyplus" to "Disney+",
            "com.wbd.stream" to "HBO Max",
            "com.hbo.hbonow" to "HBO Max",
            "tv.twitch.android.app" to "Twitch",
            "com.vimeo.android.videoapp" to "Vimeo",
            "com.mubi" to "MUBI",
            "com.apple.atve.androidtv.appletv" to "Apple TV",
        )
        // Muzik uygulamalari secilmesin
        val MUSIC_APPS = setOf(
            "com.spotify.music", "com.google.android.apps.youtube.music", "com.apple.android.music",
            "deezer.android.app", "com.soundcloud.android", "com.aspiro.tidal", "com.amazon.mp3",
        )
        const val CHANNEL = "syncwatch"
        const val CHANNEL_REACT = "syncwatch_react"
        const val ACTION_REACT = "com.musashikaan.syncwatch.REACT"
        const val ACTION_COUNTDOWN = "com.musashikaan.syncwatch.COUNTDOWN"

        // Durum seviyesi: ekrandaki noktanin rengi icin
        const val OK = 0
        const val WARN = 1
        const val ERR = 2
        const val IDLE = 3

        var onStatus: ((String) -> Unit)? = null
        var onEvent: ((String, String?) -> Unit)? = null
        var lastStatus = L.t("Bağlı değil", "Not connected")
        var lastLevel = IDLE
        var isRunning = false
        var instance: SyncService? = null
        var myName = ""
        var people: List<String> = emptyList()    // odadaki herkes (ben dahil)
        var away: List<String> = emptyList()      // farkli bolumdeki kisiler

        // Ben haric odadakiler
        fun others(): List<String> {
            val list = people.toMutableList()
            list.remove(myName)
            return list
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val client = OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).build()
    private var ws: WebSocket? = null
    private var controller: MediaController? = null
    private lateinit var msm: MediaSessionManager
    private lateinit var listenerComp: ComponentName
    private lateinit var prefs: SharedPreferences

    private var server = ""
    private var room = ""
    private var name = ""

    private var suppressUntil = 0L
    private var lastState = -1
    private var iAmBuffering = false
    private val buffering = mutableSetOf<String>()   // su an yuklenen kisiler
    private var resumeAfterOthers = false
    private var connectedToRoom = false
    private var active = false
    private var overlay: Overlay? = null
    private var retryDelay = 2000L          // 2 sn'den baslayip 30 sn'ye kadar artar
    private var retryPending = false
    private var stoppedWithError = false
    private var beatCount = 0
    private val clientId by lazy {
        prefs.getString("clientId", null) ?: java.util.UUID.randomUUID().toString().also {
            prefs.edit().putString("clientId", it).apply()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        overlay?.onConfigChanged()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Bildirimdeki butonlar (tepki / 3-2-1)
        val action = intent?.action
        if (action == ACTION_REACT || action == ACTION_COUNTDOWN) {
            if (!active) { stopSelf(); return START_NOT_STICKY }
            if (action == ACTION_REACT) sendReact(intent?.getStringExtra("emoji") ?: "👍")
            else startCountdown()
            return START_STICKY
        }

        prefs = getSharedPreferences("syncwatch", MODE_PRIVATE)
        server = prefs.getString("server", "") ?: ""
        room = prefs.getString("room", "") ?: ""
        name = prefs.getString("name", null)?.ifBlank { null } ?: L.t("Misafir", "Guest")
        myName = name

        startAsForeground()
        if (active) { overlay?.showBubble(); return START_STICKY }
        active = true
        isRunning = true
        Chat.log.clear()
        Chat.unread = 0
        instance = this
        overlay = Overlay(this)
        overlay?.showBubble()

        msm = getSystemService(MediaSessionManager::class.java)
        listenerComp = ComponentName(this, MediaListener::class.java)
        try {
            msm.addOnActiveSessionsChangedListener(sessionsListener, listenerComp, main)
            refreshController(msm.getActiveSessions(listenerComp))
        } catch (e: SecurityException) {
            stoppedWithError = true
            status(L.t("Bildirim erişimi verilmemiş! Önce izni ver.", "Notification access not granted. Grant it first."), ERR)
            stopSelf()
            return START_NOT_STICKY
        }

        connect()
        main.post(heartbeat)
        return START_STICKY
    }

    override fun onDestroy() {
        active = false
        isRunning = false
        if (instance === this) instance = null
        people = emptyList()
        away = emptyList()
        main.removeCallbacksAndMessages(null)
        ws?.close(1000, null)
        ws = null
        controller?.unregisterCallback(callback)
        overlay?.destroy()
        overlay = null
        try { msm.removeOnActiveSessionsChangedListener(sessionsListener) } catch (_: Exception) {}
        if (!stoppedWithError) status(L.t("Durduruldu", "Stopped"), IDLE)
        event("people")
        super.onDestroy()
    }

    // ---------------- Bildirimler ----------------
    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "SyncWatch", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_REACT, L.t("Tepkiler ve mesajlar", "Reactions and messages"), NotificationManager.IMPORTANCE_HIGH)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setContentTitle(L.t("SyncWatch çalışıyor", "SyncWatch is running"))
            .setContentText(L.t("Senkron izleme · oda $room", "Watching in sync · room $room"))
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(0, "👍", actionIntent(ACTION_REACT, "👍", 1))
            .addAction(0, "😂", actionIntent(ACTION_REACT, "😂", 2))
            .addAction(0, "3-2-1 ▶", actionIntent(ACTION_COUNTDOWN, null, 3))
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }

    private fun actionIntent(action: String, emoji: String?, req: Int): PendingIntent {
        val i = Intent(this, SyncService::class.java).setAction(action)
        if (emoji != null) i.putExtra("emoji", emoji)
        return PendingIntent.getService(
            this, req, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun showReactNotification(from: String, emoji: String) {
        try {
            val n = NotificationCompat.Builder(this, CHANNEL_REACT)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("$from $emoji")
                .setContentText(L.t("bir tepki gönderdi", "sent a reaction"))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setTimeoutAfter(4000)
                .build()
            getSystemService(NotificationManager::class.java).notify(2, n)
        } catch (_: Exception) {}
    }

    private fun vibrate(vararg pattern: Long) {
        try {
            @Suppress("DEPRECATION")
            val v = getSystemService(Vibrator::class.java) ?: return
            if (v.hasVibrator()) v.vibrate(VibrationEffect.createWaveform(pattern, -1))
        } catch (_: Exception) {}
    }

    private fun status(s: String, level: Int = WARN) {
        lastStatus = s
        lastLevel = level
        main.post { onStatus?.invoke(s) }
    }

    private fun event(type: String, data: String? = null) {
        main.post { onEvent?.invoke(type, data) }
    }

    // ---------------- Video uygulamasinin medya oturumu ----------------
    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { list -> refreshController(list) }

    private fun isPlaying(c: MediaController?) = c?.playbackState?.state == PlaybackState.STATE_PLAYING

    // Hangi uygulamayi senkronlayacagiz: su an oynayan video uygulamasi, yoksa en son kullanilan
    private fun pick(list: List<MediaController>?): MediaController? {
        val usable = list.orEmpty().filter { it.packageName != packageName && it.packageName !in MUSIC_APPS }
        val current = usable.firstOrNull { it.sessionToken == controller?.sessionToken }
        val playing = usable.firstOrNull { isPlaying(it) }
        if (current != null && (isPlaying(current) || playing == null)) return current
        return playing ?: usable.firstOrNull { it.packageName in VIDEO_APPS } ?: usable.firstOrNull()
    }

    private fun appName(pkg: String?): String =
        VIDEO_APPS[pkg] ?: L.t("video uygulaması", "video app")

    private fun refreshController(list: List<MediaController>?) {
        val c = pick(list)
        if (c != null && controller != null && c.sessionToken == controller?.sessionToken) return
        controller?.unregisterCallback(callback)
        controller = c
        lastState = c?.playbackState?.state ?: -1
        c?.registerCallback(callback, main)
        updateStatus()
    }

    private fun updateStatus() {
        val app = appName(controller?.packageName)
        val nf = if (controller != null) L.t("$app bulundu ✓", "$app found ✓")
                 else L.t("Netflix, YouTube vb. bir uygulamada video aç", "Open a video in Netflix, YouTube, etc.")
        val srv = if (connectedToRoom) L.t("Odaya bağlı ✓", "In the room ✓")
                  else L.t("Sunucuya bağlanıyor...", "Connecting to server...")
        status("$srv\n$nf", if (connectedToRoom && controller != null) OK else WARN)
    }

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            val s = state?.state ?: return
            if (s == lastState) return
            val prev = lastState
            lastState = s
            if (s == PlaybackState.STATE_PAUSED) saveNote()
            if (System.currentTimeMillis() < suppressUntil) return
            when (s) {
                PlaybackState.STATE_PLAYING ->
                    if (iAmBuffering) { iAmBuffering = false; send("buffer-end") } else send("play")
                PlaybackState.STATE_PAUSED -> send("pause")
                PlaybackState.STATE_BUFFERING ->
                    if (prev == PlaybackState.STATE_PLAYING) { iAmBuffering = true; send("buffer") }
            }
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) { checkEpisode() }

        override fun onSessionDestroyed() {
            controller = null
            updateStatus()
        }
    }

    private fun position(): Double? {
        val st = controller?.playbackState ?: return null
        if (st.position <= 0L) return null
        var pos = st.position.toDouble()
        if (st.state == PlaybackState.STATE_PLAYING && st.lastPositionUpdateTime > 0) {
            pos += (SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed
        }
        return pos / 1000.0
    }

    private fun canSeek(): Boolean {
        val actions = controller?.playbackState?.actions ?: return false
        return actions and PlaybackState.ACTION_SEEK_TO != 0L
    }

    private fun cmd(block: MediaController.TransportControls.() -> Unit) {
        suppressUntil = System.currentTimeMillis() + 1500
        controller?.transportControls?.block()
    }

    private fun seekIfNeeded(time: Double?, threshold: Double = 1.0) {
        if (time == null || !canSeek()) return
        val p = position() ?: return
        if (abs(p - time) > threshold) cmd { seekTo((time * 1000).toLong()) }
    }

    // Kaldigin yer: bolum adi + dakika
    private fun saveNote() {
        val pos = position() ?: return
        val md = controller?.metadata
        val title = listOfNotNull(
            md?.getString(MediaMetadata.METADATA_KEY_TITLE),
            md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        ).filter { it.isNotBlank() }.distinct().joinToString(" · ")
        prefs.edit()
            .putString("lastTitle", title.ifBlank { appName(controller?.packageName) })
            .putLong("lastPos", pos.toLong())
            .apply()
    }

    // ---------------- Tepkiler ve 3-2-1 ----------------
    private fun appVisible() = onEvent != null

    fun refreshOverlay() { overlay?.showBubble() }

    // Sohbete yeni satir: hem uygulama ekrani hem video ustundeki panel guncellenir
    private fun addChat(msg: Chat.Msg) {
        Chat.add(msg)
        if (appVisible()) { event("chat-log"); overlay?.onMessageIfOpen(msg) } else overlay?.onMessage(msg)
    }

    fun sendReact(emoji: String) {
        Chat.useEmoji(this, emoji)
        ws?.send(JSONObject().put("type", "react").put("emoji", emoji).put("from", name).toString())
        if (appVisible()) event("react", emoji) else overlay?.floatEmoji(emoji)
    }

    fun sendSticker(f: File) {
        try {
            ws?.send(JSONObject().put("type", "sticker").put("data", StickerStore.toDataUrl(f))
                .put("from", name).toString())
            Chat.markSticker(this, f)
            addChat(Chat.Msg(L.t("Sen", "You"), sticker = f.path, mine = true))
        } catch (_: Exception) {}
    }

    fun sendChat(raw: String) {
        val text = raw.take(300)
        ws?.send(JSONObject().put("type", "chat").put("text", text).put("from", name).toString())
        addChat(Chat.Msg(L.t("Sen", "You"), text = text, mine = true))
    }

    private fun showBigNotification(title: String, text: String, picture: android.graphics.Bitmap?) {
        try {
            val b = NotificationCompat.Builder(this, CHANNEL_REACT)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(title)
                .setContentText(text)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setTimeoutAfter(6000)
            if (picture != null) b.setLargeIcon(picture)
                .setStyle(NotificationCompat.BigPictureStyle().bigPicture(picture))
            getSystemService(NotificationManager::class.java).notify(3, b.build())
        } catch (_: Exception) {}
    }

    fun startCountdown() {
        send("countdown")
        doCountdown(null)
    }

    private fun doCountdown(time: Double?) {
        if (controller != null) {
            cmd { pause() }
            seekIfNeeded(time)
        }
        vibrate(0, 80, 920, 80, 920, 80, 920, 350)
        event("countdown")
        main.postDelayed({ cmd { play() } }, 3000)
    }

    // ---------------- Sunucu ----------------
    private fun connect() {
        if (!active) return
        if (server.isBlank() || room.isBlank()) {
            status(L.t("Sunucu ve oda kodu gerekli", "Server and room code are required"), ERR); return
        }
        status(L.t("Sunucuya bağlanıyor... (ilk seferde 1 dk sürebilir)", "Connecting... (first time may take ~1 min)"))
        val req = try { Request.Builder().url(server).build() } catch (e: Exception) {
            status(L.t("Sunucu adresi hatalı: wss:// ile başlamalı", "Invalid server address: must start with wss://"), ERR); return
        }
        ws?.cancel()
        ws = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(JSONObject().put("type", "join").put("room", room).put("from", name)
                    .put("id", clientId).toString())
                main.post { retryDelay = 2000L }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                main.post {
                    if (webSocket !== ws) return@post   // eski baglantidan gelen mesaji yok say
                    try { onRemote(JSONObject(text)) } catch (_: Exception) {}
                }
            }

            // Sunucu kapatmak isterse (ornegin Render yeniden basladiginda) hemen kapat ve yeniden baglan
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                retry(webSocket)
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = retry(webSocket)
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = retry(webSocket)
        })
    }

    private fun retry(from: WebSocket) {
        main.post {
            if (from !== ws || retryPending) return@post   // eski soket ya da zaten planlandi
            connectedToRoom = false
            people = emptyList()
            event("people")
            if (active) {
                retryPending = true
                status(L.t("Bağlantı koptu, tekrar deneniyor...", "Connection lost, retrying..."), ERR)
                main.postDelayed({
                    retryPending = false
                    connect()
                }, retryDelay)
                retryDelay = (retryDelay * 2).coerceAtMost(30000L)
            }
        }
    }

    private fun send(type: String, paused: Boolean? = null) {
        val o = JSONObject().put("type", type).put("from", name)
        position()?.let { o.put("time", it) }
        paused?.let { o.put("paused", it) }
        // Bolum bilgisi: farkli bolumdekiler birbirini sarmasin
        if (type in PLAYBACK) {
            myDur().takeIf { it > 0 }?.let { o.put("dur", it) }
            o.put("title", myTitle().take(80))
        }
        ws?.send(o.toString())
    }

    // ---------------- Bolum takibi ----------------
    // Ayni bolumde miyiz: bolumun suresiyle anlasilir (telefon, tablet ve bilgisayar ayni sureyi gorur)
    private val PLAYBACK = setOf("state", "play", "pause", "seek", "buffer", "buffer-end", "heartbeat", "countdown", "episode")
    private class Ep(val dur: Long, val title: String, val changedAt: Long)
    private val theirEp = HashMap<String, Ep>()
    private var lastEpKey = ""
    private var myEpChangedAt = 0L

    private fun myDur(): Long {
        val d = controller?.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        return if (d > 0) Math.round(d / 1000.0) else 0L
    }

    private fun myTitle(): String {
        val md = controller?.metadata ?: return ""
        return listOfNotNull(
            md.getString(MediaMetadata.METADATA_KEY_TITLE),
            md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        ).filter { it.isNotBlank() }.distinct().joinToString(" · ")
    }

    private fun sameDur(theirs: Long): Boolean {
        val mine = myDur()
        return theirs <= 0 || mine <= 0 || abs(theirs - mine) <= 3
    }

    private fun setAway() {
        away = theirEp.keys.toList()
        event("people")
    }

    // Bolum degisti mi (otomatik sonraki bolume gecince de): odaya haber ver
    private fun checkEpisode() {
        val d = myDur()
        if (controller == null || d <= 0) return
        val key = "${controller?.packageName}|$d"
        if (key == lastEpKey) return
        myEpChangedAt = if (lastEpKey.isEmpty()) 0L else System.currentTimeMillis()
        lastEpKey = key
        send("episode")
        if (theirEp.entries.removeAll { sameDur(it.value.dur) }) {
            setAway()
            if (theirEp.isEmpty()) updateStatus()
        }
    }

    private fun canSkipNext(): Boolean {
        val actions = controller?.playbackState?.actions ?: return false
        return actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L
    }

    fun skipToNext() {
        if (controller == null) return
        cmd { skipToNext() }
    }

    private fun announceElsewhere(who: String) {
        val e = theirEp[who] ?: return
        val theyMoved = e.changedAt > myEpChangedAt
        val iMoved = myEpChangedAt > e.changedAt
        val what = when {
            theyMoved -> L.t("başka bölüme geçti", "moved to another episode")
            iMoved -> L.t("henüz bu bölüme geçmedi, onu bekle", "hasn't reached this episode yet, wait for them")
            else -> L.t("başka bir bölümde", "is on another episode")
        }
        val txt = "⚠ $who $what" + (if (e.title.isNotBlank()) " — ${e.title}" else "")
        status(txt, WARN)
        vibrate(0, 40, 80, 40)
        addChat(Chat.Msg("", text = txt, system = true, alert = true,
            action = if (theyMoved && canSkipNext()) "next" else null))
        setAway()
    }

    private fun JSONObject.timeOrNull(): Double? = if (has("time")) optDouble("time") else null

    private fun onRemote(m: JSONObject) {
        val time = m.timeOrNull()
        val type = m.optString("type")
        val who = m.optString("from").ifBlank { L.t("Biri", "Someone") }
        m.optJSONArray("people")?.let { arr: JSONArray ->
            people = (0 until arr.length()).map { arr.optString(it) }
        }

        if (type == "peer-left" && theirEp.remove(who) != null) setAway()
        // Farkli bolumdeyse oynatma komutlarini uygulama (yoksa bolumu basa aliyordu), sadece uyar
        if (type in PLAYBACK && m.optString("reason") != "ad") {
            val dur = m.optLong("dur", 0L)
            if (!sameDur(dur)) {
                val prev = theirEp[who]
                val title = m.optString("title").ifBlank { prev?.title ?: "" }
                val changedAt = if (type == "episode") System.currentTimeMillis() else prev?.changedAt ?: 0L
                theirEp[who] = Ep(dur, title, changedAt)
                if (type == "episode" || prev == null || prev.dur != dur) announceElsewhere(who)
                return
            }
            if (theirEp.remove(who) != null) { setAway(); updateStatus() }
            // Ayni bolume geldi (ya da biz geldik): konumu esitle
            if (type == "episode") {
                if (controller != null) send("state", lastState != PlaybackState.STATE_PLAYING)
                return
            }
        }

        when (type) {
            "joined" -> {
                connectedToRoom = true
                updateStatus()
                event("people")
            }
            "error" -> {
                val msg = if (m.optString("code") == "room-full")
                    L.t("Oda dolu (en fazla ${m.optInt("max", 8)} kişi)", "Room is full (max ${m.optInt("max", 8)} people)")
                else L.t("Sunucu dolu, sonra tekrar dene", "Server is full, try again later")
                stoppedWithError = true
                status(msg, ERR)
                stopSelf()
            }
            "peer-joined" -> {
                connectedToRoom = true
                status(L.t("Odaya bağlı ✓ - $who katıldı", "In the room ✓ - $who joined"), OK)
                if (controller != null) send("state", lastState != PlaybackState.STATE_PLAYING)
                event("peer-joined", who)
                addChat(Chat.Msg("", text = "👋 " + L.t("$who katıldı", "$who joined"), system = true))
            }
            "hello" -> event("people")
            "peer-left" -> {
                buffering.remove(who)
                status(L.t("Odaya bağlı ✓ - $who ayrıldı", "In the room ✓ - $who left"), OK)
                event("people")
                addChat(Chat.Msg("", text = L.t("$who ayrıldı", "$who left"), system = true))
                maybeResume(time)
            }
            "state" -> {
                seekIfNeeded(time)
                val paused = m.optBoolean("paused", true)
                main.postDelayed({ cmd { if (paused) pause() else play() } }, 400)
            }
            "play" -> {
                seekIfNeeded(time)
                main.postDelayed({ cmd { play() } }, 300)
            }
            "pause" -> {
                cmd { pause() }
                seekIfNeeded(time)
                vibrate(0, 60)
            }
            "seek" -> seekIfNeeded(time)
            "buffer" -> {
                buffering.add(who)
                if (lastState == PlaybackState.STATE_PLAYING) {
                    resumeAfterOthers = true
                    cmd { pause() }
                }
            }
            "buffer-end" -> {
                buffering.remove(who)
                maybeResume(time)
            }
            "heartbeat" -> {
                val p = position()
                if (time != null && p != null && lastState == PlaybackState.STATE_PLAYING &&
                    buffering.isEmpty() && time - p > 2
                ) seekIfNeeded(time, 2.0)
            }
            "react" -> {
                val emoji = m.optString("emoji", "👍").take(8)
                vibrate(0, 40, 80, 40)
                when {
                    appVisible() -> event("react", emoji)
                    overlay?.can() == true -> overlay?.floatEmoji(emoji, who)
                    else -> showReactNotification(who, emoji)
                }
            }
            "sticker" -> {
                val data = m.optString("data")
                val f = StickerStore.saveReceived(this, data) ?: return
                val bmp = StickerStore.load(f)
                vibrate(0, 40, 80, 40)
                Chat.add(Chat.Msg(who, sticker = f.path))
                when {
                    appVisible() -> { event("sticker", f.path); event("chat-log"); overlay?.onMessageIfOpen(Chat.log.last()) }
                    overlay?.can() == true -> overlay?.onMessage(Chat.log.last())
                    else -> showBigNotification(who, L.t("bir çıkartma gönderdi", "sent a sticker"), bmp)
                }
            }
            "chat" -> {
                val text = m.optString("text").take(300)
                if (text.isBlank()) return
                vibrate(0, 50)
                Chat.add(Chat.Msg(who, text = text))
                when {
                    appVisible() -> { event("chat-log"); overlay?.onMessageIfOpen(Chat.log.last()) }
                    overlay?.can() == true -> overlay?.onMessage(Chat.log.last())
                    else -> showBigNotification(who, text, null)
                }
            }
            "countdown" -> doCountdown(time)
        }
    }

    // Yuklenen kimse kalmadiysa devam et
    private fun maybeResume(time: Double?) {
        if (buffering.isNotEmpty() || !resumeAfterOthers) return
        resumeAfterOthers = false
        seekIfNeeded(time)
        main.postDelayed({ cmd { play() } }, 300)
    }

    // Her 3 sn: konum gonder, birlikte izleme suresini say, kaldigin yeri kaydet
    private val heartbeat = object : Runnable {
        override fun run() {
            beatCount++
            if (beatCount % 2 == 0) {
                try { refreshController(msm.getActiveSessions(listenerComp)) } catch (_: Exception) {}
            }
            if (beatCount % 80 == 0) ws?.send("{\"type\":\"ping\"}")   // ~4 dk
            if (lastState == PlaybackState.STATE_PLAYING && !iAmBuffering) {
                if (position() != null) send("heartbeat", false)
                if (others().isNotEmpty() && connectedToRoom) {
                    prefs.edit().putLong("total", prefs.getLong("total", 0L) + 3).apply()
                }
                saveNote()
            }
            main.postDelayed(this, 3000)
        }
    }
}
