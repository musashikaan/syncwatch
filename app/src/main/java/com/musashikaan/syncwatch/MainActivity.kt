package com.musashikaan.syncwatch

import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import java.io.File

class MainActivity : AppCompatActivity() {

    companion object {

        // Yayindan once kendi sunucu adresini buraya yazarsan kullanicilar bu alani doldurmak zorunda kalmaz
        const val DEFAULT_SERVER = ""
    }

    private val themes = listOf("#5B5BF0", "#E50914", "#1DB954", "#F4B400") // mor, kirmizi, yesil, altin

    private val muted = Color.parseColor("#9A9AA5")
    private val glass = Color.argb(26, 255, 255, 255)
    private val glassStroke = Color.argb(38, 255, 255, 255)
    private val green = Color.parseColor("#2ECC71")
    private var accent = Color.parseColor("#5B5BF0")

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var prefs: SharedPreferences
    private lateinit var frame: FrameLayout
    private lateinit var statusText: TextView
    private lateinit var statusDot: GradientDrawable
    private lateinit var permCard: LinearLayout
    private lateinit var mainBtn: Button
    private lateinit var roomText: TextView
    private lateinit var peopleText: TextView
    private lateinit var peopleDot: GradientDrawable
    private lateinit var totalText: TextView
    private lateinit var lastText: TextView
    private lateinit var logo: TextView
    private var dp = 1f
    private var resumed = false
    private var myName = ""
    private lateinit var overlayCard: LinearLayout
    private lateinit var stickerRow: LinearLayout
    private lateinit var emojiRow: LinearLayout
    private lateinit var chatLog: LinearLayout
    private lateinit var chatScroll: ScrollView

    // Galeriden / dosyalardan cikartma secme
    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNullOrEmpty()) return@registerForActivityResult
        Thread {
            var ok = 0
            for (u in uris) if (StickerStore.add(this, u)) ok++
            runOnUiThread { rebuildStickers(); toast(L.t("$ok çıkartma eklendi", "$ok sticker(s) added")) }
        }.start()
    }

    // ---------------- Yardimcilar ----------------
    private fun px(v: Int) = (v * dp).toInt()

    private fun rounded(color: Int, radius: Int, strokeColor: Int? = null) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = px(radius).toFloat()
        if (strokeColor != null) setStroke(px(1), strokeColor)
    }

    private fun tv(t: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false): TextView {
        val v = TextView(this)
        v.text = t
        v.textSize = size
        v.setTextColor(color)
        if (bold) v.typeface = Typeface.DEFAULT_BOLD
        return v
    }

    private fun spacer(h: Int): View {
        val v = View(this)
        v.layoutParams = LinearLayout.LayoutParams(-1, px(h))
        return v
    }

    private fun glassCard(): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.background = rounded(glass, 18, glassStroke)
        c.setPadding(px(16), px(14), px(16), px(14))
        return c
    }

    private fun darken(color: Int, f: Float) = Color.rgb(
        (Color.red(color) * f).toInt(), (Color.green(color) * f).toInt(), (Color.blue(color) * f).toInt()
    )

    private fun formatClock(sec: Long): String {
        val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
        return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
    }

    private fun formatTotal(sec: Long): String {
        val h = sec / 3600; val m = (sec % 3600) / 60
        return if (h > 0) L.t("$h sa $m dk", "$h h $m min") else L.t("$m dk", "$m min")
    }

    // ---------------- Ekran ----------------
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dp = resources.displayMetrics.density
        prefs = getSharedPreferences("syncwatch", MODE_PRIVATE)
        accent = Color.parseColor(prefs.getString("accent", themes[0]) ?: themes[0])
        myName = prefs.getString("name", "") ?: ""

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(px(22), px(36), px(22), px(28))

        val scroll = ScrollView(this)
        scroll.isFillViewport = true
        scroll.addView(root)

        // Baslik
        root.addView(tv("SyncWatch", 32f, bold = true))
        root.addView(tv(L.t("Netflix, YouTube ve daha fazlasını birlikte izle", "Watch Netflix, YouTube and more together"), 16f, accent).apply {
            setPadding(0, px(4), 0, 0)
        })
        root.addView(spacer(24))

        // Oda karti: kimler var
        val roomCard = glassCard()
        roomCard.gravity = Gravity.CENTER_HORIZONTAL
        roomText = tv("", 20f, bold = true)
        roomText.gravity = Gravity.CENTER
        roomCard.addView(roomText)
        val peopleRow = LinearLayout(this)
        peopleRow.orientation = LinearLayout.HORIZONTAL
        peopleRow.gravity = Gravity.CENTER
        peopleRow.setPadding(0, px(6), 0, 0)
        peopleDot = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(muted) }
        val pd = View(this)
        pd.background = peopleDot
        pd.layoutParams = LinearLayout.LayoutParams(px(8), px(8)).apply { marginEnd = px(8) }
        peopleRow.addView(pd)
        peopleText = tv("", 13f, muted)
        peopleRow.addView(peopleText)
        roomCard.addView(peopleRow)
        root.addView(roomCard)
        root.addView(spacer(12))

        // Istatistik karti: birlikte izleme + kaldigin yer
        val stats = glassCard()
        totalText = tv("", 15f, bold = true)
        lastText = tv("", 13f, muted)
        lastText.setPadding(0, px(4), 0, 0)
        stats.addView(totalText)
        stats.addView(lastText)
        root.addView(stats)
        root.addView(spacer(12))

        // Baglanti durumu
        statusDot = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(muted) }
        val dot = View(this)
        dot.background = statusDot
        dot.layoutParams = LinearLayout.LayoutParams(px(10), px(10)).apply { marginEnd = px(12) }
        statusText = tv(SyncService.lastStatus, 14f, Color.parseColor("#E6E6EA"))
        val statusRow = glassCard()
        statusRow.orientation = LinearLayout.HORIZONTAL
        statusRow.gravity = Gravity.CENTER_VERTICAL
        statusRow.addView(dot)
        statusRow.addView(statusText)
        root.addView(statusRow)
        root.addView(spacer(12))

        // Izin karti (izin verilince gizlenir)
        permCard = LinearLayout(this)
        permCard.orientation = LinearLayout.VERTICAL
        permCard.background = rounded(Color.argb(60, 229, 9, 20), 18, Color.argb(120, 229, 9, 20))
        permCard.setPadding(px(16), px(14), px(16), px(14))
        permCard.addView(tv(L.t("İlk kurulum: bildirim erişimi", "First setup: notification access"), 14f, bold = true))
        permCard.addView(tv(L.t("Videoları durdurup oynatabilmek için açılan listede SyncWatch'ı etkinleştir. Bildirimlerin okunmaz veya kaydedilmez; sadece medya kontrolü için gerekir.",
            "To pause/play videos, enable SyncWatch in the list that opens. Your notifications are never read or stored; this is only needed for media control."), 13f, muted).apply {
            setPadding(0, px(4), 0, px(12))
        })
        val permBtn = Button(this)
        permBtn.text = L.t("İzni ver", "Grant access")
        permBtn.isAllCaps = false
        permBtn.setTextColor(Color.WHITE)
        permBtn.background = rounded(Color.TRANSPARENT, 12, Color.WHITE)
        permBtn.stateListAnimator = null
        permBtn.setOnClickListener { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        permCard.addView(permBtn, LinearLayout.LayoutParams(-1, px(44)))
        root.addView(permCard)
        root.addView(spacer(12))

        overlayCard = LinearLayout(this)
        overlayCard.orientation = LinearLayout.VERTICAL
        overlayCard.background = rounded(glass, 18, accent)
        overlayCard.setPadding(px(16), px(14), px(16), px(14))
        overlayCard.addView(tv(L.t("Videonun üstünde göster", "Show over the video"), 14f, bold = true))
        overlayCard.addView(tv(L.t("Çıkartmalar, mesajlar ve ▶ balonu videonun üstünde görünsün diye SyncWatch'a izin ver.",
            "Allow SyncWatch to show stickers, messages and the ▶ bubble on top of the video."), 13f, muted).apply {
            setPadding(0, px(4), 0, px(12))
        })
        val ovBtn = Button(this)
        ovBtn.text = L.t("İzni ver", "Allow")
        ovBtn.isAllCaps = false
        ovBtn.setTextColor(Color.WHITE)
        ovBtn.background = rounded(Color.TRANSPARENT, 12, Color.WHITE)
        ovBtn.stateListAnimator = null
        ovBtn.setOnClickListener {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        overlayCard.addView(ovBtn, LinearLayout.LayoutParams(-1, px(44)))
        root.addView(overlayCard)
        root.addView(spacer(12))

        // Sohbet karti: gecmis + mesaj yazma (video ustundeki panelle ayni gecmis)
        val chatCard = glassCard()
        chatCard.addView(tv("💬  " + L.t("Sohbet", "Chat"), 14f, bold = true).apply { setPadding(0, 0, 0, px(8)) })
        chatScroll = ScrollView(this)
        chatLog = LinearLayout(this)
        chatLog.orientation = LinearLayout.VERTICAL
        chatScroll.addView(chatLog)
        chatScroll.background = rounded(Color.argb(60, 0, 0, 0), 12)
        chatScroll.setPadding(px(10), px(6), px(10), px(8))
        chatCard.addView(chatScroll, LinearLayout.LayoutParams(-1, px(240)))
        val chatRow = LinearLayout(this)
        chatRow.orientation = LinearLayout.HORIZONTAL
        chatRow.setPadding(0, px(10), 0, 0)
        val chatIn = EditText(this)
        chatIn.hint = L.t("Bir şey yaz...", "Say something...")
        chatIn.textSize = 15f
        chatIn.setTextColor(Color.WHITE)
        chatIn.setHintTextColor(Color.parseColor("#66666F"))
        chatIn.background = rounded(Color.argb(70, 0, 0, 0), 12)
        chatIn.setPadding(px(14), px(12), px(14), px(12))
        chatIn.isSingleLine = true
        chatRow.addView(chatIn, LinearLayout.LayoutParams(0, -2, 1f))
        val chatBtn = Button(this)
        chatBtn.text = L.t("Gönder", "Send")
        chatBtn.isAllCaps = false
        chatBtn.setTextColor(Color.WHITE)
        chatBtn.background = rounded(accent, 12)
        chatBtn.stateListAnimator = null
        chatBtn.setOnClickListener {
            val t = chatIn.text.toString().trim()
            val s = SyncService.instance
            if (s == null) toast(L.t("Önce bağlan", "Connect first"))
            else if (t.isNotEmpty()) { s.sendChat(t); chatIn.setText("") }
        }
        chatRow.addView(chatBtn, LinearLayout.LayoutParams(-2, px(48)).apply { marginStart = px(8) })
        chatCard.addView(chatRow)
        root.addView(chatCard)
        root.addView(spacer(12))

        // Tepkiler (son kullanilan 5 + tum liste), 3-2-1 ve cikartmalar
        val actions = glassCard()
        actions.addView(tv(L.t("Tepki gönder", "Send a reaction"), 12f, muted).apply { setPadding(0, 0, 0, px(8)) })
        emojiRow = LinearLayout(this)
        emojiRow.orientation = LinearLayout.HORIZONTAL
        actions.addView(emojiRow)
        rebuildEmojis()
        val cdBtn = Button(this)
        cdBtn.text = L.t("Hazır mısınız?  3 · 2 · 1  ▶", "Ready?  3 · 2 · 1  ▶")
        cdBtn.isAllCaps = false
        cdBtn.textSize = 15f
        cdBtn.typeface = Typeface.DEFAULT_BOLD
        cdBtn.setTextColor(Color.WHITE)
        cdBtn.background = rounded(Color.TRANSPARENT, 14, accent)
        cdBtn.stateListAnimator = null
        cdBtn.setOnClickListener {
            val s = SyncService.instance
            if (s == null) toast(L.t("Önce bağlan", "Connect first")) else s.startCountdown()
        }
        actions.addView(cdBtn, LinearLayout.LayoutParams(-1, px(50)).apply { topMargin = px(12) })

        actions.addView(tv(L.t("Çıkartmalar  (gönder: dokun · sil: basılı tut)", "Stickers  (send: tap · delete: long press)"), 12f, muted).apply { setPadding(0, px(16), 0, px(8)) })
        stickerRow = LinearLayout(this)
        stickerRow.orientation = LinearLayout.HORIZONTAL
        val hs = HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        hs.addView(stickerRow)
        actions.addView(hs)
        root.addView(actions)
        root.addView(spacer(12))

        // Ayarlar
        val settings = glassCard()
        fun field(caption: String, hint: String, value: String): EditText {
            settings.addView(tv(caption, 12f, muted).apply { setPadding(px(2), px(6), 0, px(6)) })
            val e = EditText(this)
            e.hint = hint
            e.setText(value)
            e.textSize = 15f
            e.setTextColor(Color.WHITE)
            e.setHintTextColor(Color.parseColor("#66666F"))
            e.background = rounded(Color.argb(70, 0, 0, 0), 12)
            e.setPadding(px(14), px(12), px(14), px(12))
            e.isSingleLine = true
            e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            settings.addView(e, LinearLayout.LayoutParams(-1, -2))
            return e
        }
        val server = field(L.t("Sunucu", "Server"), "wss://...", prefs.getString("server", DEFAULT_SERVER) ?: DEFAULT_SERVER)
        val room = field(L.t("Oda kodu", "Room code"), L.t("herkeste aynı olmalı", "must be the same for everyone"), prefs.getString("room", "") ?: "")
        val genBtn = Button(this)
        genBtn.text = L.t("🎲 Yeni oda kodu üret ve kopyala", "🎲 Generate & copy a room code")
        genBtn.isAllCaps = false
        genBtn.setTextColor(Color.WHITE)
        genBtn.background = rounded(Color.TRANSPARENT, 12, glassStroke)
        genBtn.stateListAnimator = null
        genBtn.setOnClickListener {
            val code = newRoomCode()
            room.setText(code)
            val cm = getSystemService(android.content.ClipboardManager::class.java)
            cm?.setPrimaryClip(android.content.ClipData.newPlainText("room", code))
            toast(L.t("Oda kodu kopyalandı, arkadaşlarına gönder", "Room code copied, send it to your friends"))
        }
        settings.addView(genBtn, LinearLayout.LayoutParams(-1, px(44)).apply { topMargin = px(8) })
        val name = field(L.t("Adın", "Your name"), L.t("ör. Ayşe", "e.g. Alex"), myName)

        // Tema rengi
        settings.addView(tv(L.t("Tema rengi", "Theme color"), 12f, muted).apply { setPadding(px(2), px(14), 0, px(8)) })
        val themeRow = LinearLayout(this)
        themeRow.orientation = LinearLayout.HORIZONTAL
        for (hex in themes) {
            val c = Color.parseColor(hex)
            val chip = View(this)
            chip.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(c)
                if (c == accent) setStroke(px(3), Color.WHITE)
            }
            chip.setOnClickListener {
                prefs.edit().putString("accent", hex).apply()
                recreate()
            }
            themeRow.addView(chip, LinearLayout.LayoutParams(px(36), px(36)).apply { marginEnd = px(14) })
        }
        settings.addView(themeRow)
        root.addView(settings)
        root.addView(spacer(16))

        // Ana buton
        mainBtn = Button(this)
        mainBtn.isAllCaps = false
        mainBtn.textSize = 16f
        mainBtn.typeface = Typeface.DEFAULT_BOLD
        mainBtn.setTextColor(Color.WHITE)
        mainBtn.stateListAnimator = null
        mainBtn.setOnClickListener {
            if (SyncService.isRunning) {
                stopService(Intent(this, SyncService::class.java))
                SyncService.isRunning = false
            } else {
                myName = name.text.toString().trim().take(20).ifEmpty { L.t("Misafir", "Guest") }
                prefs.edit()
                    .putString("server", server.text.toString().trim())
                    .putString("room", room.text.toString().trim())
                    .putString("name", myName)
                    .apply()
                if (Build.VERSION.SDK_INT >= 33) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
                }
                startForegroundService(Intent(this, SyncService::class.java))
                SyncService.isRunning = true
            }
            refreshAll()
        }
        root.addView(mainBtn, LinearLayout.LayoutParams(-1, px(56)))
        root.addView(spacer(14))
        root.addView(tv(L.t("Bağlandıktan sonra Netflix, YouTube, Prime Video gibi bir uygulamada aynı videoyu açın. Bildirimdeki butonlarla izlerken de tepki ve 3-2-1 gönderebilirsin.",
            "After connecting, open the same video in Netflix, YouTube, Prime Video or similar. You can also send reactions and 3-2-1 from the notification."), 12f, muted).apply {
            gravity = Gravity.CENTER
        })

        // Gradyan arka plan
        frame = FrameLayout(this)
        frame.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(darken(accent, 0.35f), Color.parseColor("#0B0B10"), Color.parseColor("#07070A"))
        )
        frame.fitsSystemWindows = true
        frame.addView(scroll)

        if (savedInstanceState == null) {
            val splash = buildSplash()
            frame.addView(splash)
            setContentView(frame)
            playSplash(splash, root)
        } else {
            setContentView(frame)
        }
        handleIntent(intent)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // Tahmin edilmesi zor oda kodu, ornek: "movie-7k3p9q"
    private fun newRoomCode(): String {
        val words = listOf("film", "dizi", "popcorn", "cinema", "sofa", "movie", "night", "party")
        val chars = "abcdefghjkmnpqrstuvwxyz23456789"
        val rnd = java.security.SecureRandom()
        return words[rnd.nextInt(words.size)] + "-" + (1..6).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
    }

    // ---------------- Sohbet ----------------
    private fun rebuildChat() {
        chatLog.removeAllViews()
        if (Chat.log.isEmpty()) {
            chatLog.addView(tv(L.t("Henüz mesaj yok. Bağlanınca odadakilerle burada ya da video izlerken 💬 balonundan yazışabilirsin.",
                "No messages yet. Once connected, chat here or from the 💬 bubble while watching."), 13f, muted).apply {
                setPadding(0, px(6), 0, 0)
            })
            return
        }
        for (m in Chat.log.takeLast(100)) {
            val lp = LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(6) }
            val v: View
            if (m.system) {
                val t = tv(m.text ?: "", 12f, if (m.alert) Color.parseColor("#F5A623") else muted)
                if (m.action == "next") {
                    val col = LinearLayout(this)
                    col.orientation = LinearLayout.VERTICAL
                    col.gravity = Gravity.CENTER_HORIZONTAL
                    col.addView(t)
                    val b = Button(this)
                    b.text = "⏭  " + L.t("Sonraki bölüme geç", "Go to next episode")
                    b.isAllCaps = false
                    b.setTextColor(Color.WHITE)
                    b.background = rounded(Color.parseColor("#F5A623"), 12)
                    b.stateListAnimator = null
                    b.setOnClickListener { SyncService.instance?.skipToNext() }
                    col.addView(b, LinearLayout.LayoutParams(-2, px(40)).apply { topMargin = px(6) })
                    v = col
                } else v = t
                lp.gravity = Gravity.CENTER_HORIZONTAL
            } else {
                val b = LinearLayout(this)
                b.orientation = LinearLayout.VERTICAL
                val bmp = m.sticker?.let { StickerStore.load(File(it)) }
                if (bmp == null) {
                    b.background = rounded(if (m.mine) accent else glass, 14)
                    b.setPadding(px(10), px(6), px(10), px(7))
                }
                if (!m.mine) b.addView(tv(m.who, 11f, Chat.colorOf(m.who), bold = true))
                if (bmp != null) {
                    val iv = ImageView(this)
                    iv.setImageBitmap(bmp)
                    iv.scaleType = ImageView.ScaleType.FIT_CENTER
                    b.addView(iv, LinearLayout.LayoutParams(px(96), px(96)))
                } else {
                    b.addView(tv(m.text ?: "", 15f).apply { maxWidth = (resources.displayMetrics.widthPixels * 0.62f).toInt() })
                }
                v = b
                lp.gravity = if (m.mine) Gravity.END else Gravity.START
            }
            chatLog.addView(v, lp)
        }
        chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun rebuildEmojis() {
        emojiRow.removeAllViews()
        val send = { e: String ->
            val s = SyncService.instance
            if (s == null) toast(L.t("Önce bağlan", "Connect first")) else s.sendReact(e)
        }
        for (e in Chat.recentEmojis(this)) {
            val b = tv(e, 24f)
            b.gravity = Gravity.CENTER
            b.background = rounded(glass, 14)
            b.setOnClickListener { send(e) }
            emojiRow.addView(b, LinearLayout.LayoutParams(0, px(54), 1f).apply { marginStart = px(3); marginEnd = px(3) })
        }
        // Tum emojiler
        val more = tv("😀＋", 18f)
        more.gravity = Gravity.CENTER
        more.background = rounded(Color.TRANSPARENT, 14, glassStroke)
        more.setOnClickListener {
            val grid = android.widget.GridLayout(this)
            grid.columnCount = 6
            grid.setPadding(px(12), px(12), px(12), px(4))
            val dlg = android.app.AlertDialog.Builder(this).setView(grid).create()
            for (e in Chat.ALL_EMOJIS) {
                val t = tv(e, 26f)
                t.gravity = Gravity.CENTER
                t.setOnClickListener { send(e); dlg.dismiss() }
                grid.addView(t, android.widget.GridLayout.LayoutParams().apply { width = px(46); height = px(50) })
            }
            dlg.show()
        }
        emojiRow.addView(more, LinearLayout.LayoutParams(0, px(54), 1f).apply { marginStart = px(3); marginEnd = px(3) })
    }

    // Video ustundeki paneldeki "+" -> galeriden cikartma sec
    private fun handleIntent(i: Intent?) {
        if (i?.getBooleanExtra("addSticker", false) == true) {
            i.removeExtra("addSticker")
            picker.launch(arrayOf("image/*"))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    // ---------------- Cikartmalar ----------------
    private fun rebuildStickers() {
        stickerRow.removeAllViews()
        val add = tv("+", 30f, Color.WHITE)
        add.gravity = Gravity.CENTER
        add.background = rounded(glass, 14, glassStroke)
        add.setOnClickListener { picker.launch(arrayOf("image/*")) }
        stickerRow.addView(add, LinearLayout.LayoutParams(px(64), px(64)).apply { marginEnd = px(8) })
        val recent = Chat.recentStickers(this)
        for (f in recent + StickerStore.list(this).filter { it !in recent }) {
            val iv = ImageView(this)
            iv.setImageBitmap(StickerStore.load(f))
            iv.scaleType = ImageView.ScaleType.FIT_CENTER
            iv.setOnClickListener {
                val s = SyncService.instance
                if (s == null) toast(L.t("Önce bağlan", "Connect first")) else s.sendSticker(f)
            }
            iv.setOnLongClickListener {
                StickerStore.delete(f)
                rebuildStickers()
                toast(L.t("Çıkartma silindi", "Sticker deleted"))
                true
            }
            stickerRow.addView(iv, LinearLayout.LayoutParams(px(64), px(64)).apply { marginEnd = px(8) })
        }
    }

    private fun floatImage(bmp: android.graphics.Bitmap) {
        val iv = ImageView(this)
        iv.setImageBitmap(bmp)
        iv.alpha = 0f; iv.scaleX = 0.4f; iv.scaleY = 0.4f
        frame.addView(iv, FrameLayout.LayoutParams(px(170), px(170), Gravity.CENTER))
        iv.animate().alpha(1f).scaleX(1f).scaleY(1f)
            .setInterpolator(OvershootInterpolator(1.6f)).setDuration(400)
            .withEndAction {
                iv.animate().alpha(0f).setStartDelay(2200).setDuration(400)
                    .withEndAction { frame.removeView(iv) }.start()
            }.start()
    }

    private fun showChatBubble(text: String) {
        val t = tv(text, 16f)
        t.background = rounded(Color.argb(220, 0, 0, 0), 14)
        t.setPadding(px(14), px(8), px(14), px(8))
        t.alpha = 0f
        frame.addView(t, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = px(90)
        })
        t.animate().alpha(1f).setDuration(250).withEndAction {
            t.animate().alpha(0f).setStartDelay(5000).setDuration(400)
                .withEndAction { frame.removeView(t) }.start()
        }.start()
    }

    // ---------------- Guncellemeler ----------------
    private fun refreshAll() {
        // ana buton
        if (SyncService.isRunning) {
            mainBtn.text = L.t("Bağlantıyı kes", "Disconnect")
            mainBtn.background = rounded(glass, 28, glassStroke)
        } else {
            mainBtn.text = L.t("Bağlan", "Connect")
            mainBtn.background = rounded(accent, 28)
        }
        // oda karti
        val room = prefs.getString("room", "") ?: ""
        roomText.text = if (room.isBlank()) L.t("Henüz oda yok", "No room yet") else L.t("Oda: $room", "Room: $room")
        val others = SyncService.others()
        val away = SyncService.away.filter { it in others }
        when {
            !SyncService.isRunning -> { peopleText.text = L.t("bağlı değilsin", "not connected"); peopleDot.setColor(muted) }
            away.isNotEmpty() -> {
                peopleText.text = "⚠ " + away.joinToString(", ") + " " + L.t("başka bölümde", "is on another episode")
                peopleDot.setColor(Color.parseColor("#F5A623"))
            }
            others.isNotEmpty() -> {
                peopleText.text = L.t("${others.joinToString(", ")} çevrimiçi", "${others.joinToString(", ")} online")
                peopleDot.setColor(green)
            }
            else -> { peopleText.text = L.t("diğerleri bekleniyor...", "waiting for others..."); peopleDot.setColor(Color.parseColor("#F5A623")) }
        }
        // istatistikler
        totalText.text = L.t("Birlikte izleme: ", "Watched together: ") + formatTotal(prefs.getLong("total", 0L))
        val lt = prefs.getString("lastTitle", null)
        lastText.text = if (lt == null) L.t("Henüz kayıtlı bölüm yok", "No saved episode yet")
            else L.t("En son: ", "Last watched: ") + "$lt · ${formatClock(prefs.getLong("lastPos", 0L))}"
    }

    private fun setStatus(s: String) {
        statusText.text = s
        val color = when (SyncService.lastLevel) {
            SyncService.OK -> green
            SyncService.ERR -> Color.parseColor("#FF5A5F")
            SyncService.IDLE -> muted
            else -> Color.parseColor("#F5A623")
        }
        statusDot.setColor(color)
        refreshAll()
    }

    private val ticker = object : Runnable {
        override fun run() {
            refreshAll()
            if (resumed) ui.postDelayed(this, 1000)
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        val granted = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        permCard.visibility = if (granted) View.GONE else View.VISIBLE
        overlayCard.visibility = if (Settings.canDrawOverlays(this)) View.GONE else View.VISIBLE
        SyncService.instance?.refreshOverlay()
        rebuildStickers()
        setStatus(SyncService.lastStatus)
        SyncService.onStatus = { s -> setStatus(s) }
        SyncService.onEvent = { type, data ->
            when (type) {
                "peer-joined" -> { refreshAll(); joinedBanner(data ?: "") }
                "people" -> refreshAll()
                "react" -> { floatEmoji(data ?: "👍"); rebuildEmojis() }
                "countdown" -> showCountdown()
                "sticker" -> rebuildStickers()
                "chat-log" -> { rebuildStickers(); rebuildChat() }
            }
        }
        rebuildChat()
        rebuildEmojis()
        Chat.unread = 0
        ui.post(ticker)
        Updater.check(this)
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        ui.removeCallbacks(ticker)
        SyncService.onStatus = null
        SyncService.onEvent = null
        Updater.stop(this)
    }

    // ---------------- Animasyonlar ----------------
    private fun overlayText(t: String, size: Float, color: Int = Color.WHITE): TextView {
        val v = tv(t, size, color, bold = true)
        v.gravity = Gravity.CENTER
        frame.addView(v, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        return v
    }

    // Biri odaya girince ustten kisa bir bildirim kayar
    private fun joinedBanner(who: String) {
        val t = tv("👋  " + L.t("$who katıldı", "$who joined"), 16f, bold = true)
        t.background = rounded(accent, 20)
        t.setPadding(px(18), px(10), px(18), px(10))
        frame.addView(t, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = px(24)
        })
        t.translationY = -px(80).toFloat()
        t.animate().translationY(0f).setInterpolator(OvershootInterpolator(1.2f)).setDuration(400)
            .withEndAction {
                t.animate().translationY(-px(80).toFloat()).alpha(0f).setStartDelay(2200).setDuration(350)
                    .withEndAction { frame.removeView(t) }.start()
            }.start()
    }

    // Tepki: buyuk emoji alttan yukari suzulur
    private fun floatEmoji(e: String) {
        val v = overlayText(e, 72f)
        v.translationY = px(160).toFloat()
        v.scaleX = 0.4f; v.scaleY = 0.4f
        v.alpha = 0f
        v.animate().translationY(-px(80).toFloat()).scaleX(1.2f).scaleY(1.2f).alpha(1f)
            .setInterpolator(OvershootInterpolator(1.5f)).setDuration(600)
            .withEndAction {
                v.animate().translationYBy(-px(120).toFloat()).alpha(0f).setDuration(700)
                    .setInterpolator(AccelerateInterpolator())
                    .withEndAction { frame.removeView(v) }.start()
            }.start()
    }

    // 3 - 2 - 1 - ▶
    private fun showCountdown() {
        val steps = listOf("3", "2", "1", "▶")
        steps.forEachIndexed { i, s ->
            ui.postDelayed({
                val v = overlayText(s, 120f, if (s == "▶") accent else Color.WHITE)
                v.scaleX = 0.3f; v.scaleY = 0.3f; v.alpha = 0f
                v.animate().scaleX(1f).scaleY(1f).alpha(1f)
                    .setInterpolator(OvershootInterpolator(2f)).setDuration(350)
                    .withEndAction {
                        v.animate().alpha(0f).scaleX(1.4f).scaleY(1.4f).setStartDelay(350).setDuration(250)
                            .withEndAction { frame.removeView(v) }.start()
                    }.start()
            }, i * 1000L)
        }
    }

    // ---------------- Acilis ekrani ----------------
    private fun buildSplash(): LinearLayout {
        logo = tv("▶", 64f, Color.WHITE)
        logo.gravity = Gravity.CENTER
        logo.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(accent) }
        logo.layoutParams = LinearLayout.LayoutParams(px(120), px(120)).apply { gravity = Gravity.CENTER_HORIZONTAL }
        val title = tv("SyncWatch", 36f, bold = true)
        title.gravity = Gravity.CENTER
        title.setPadding(0, px(16), 0, 0)
        val sub = tv(L.t("Birlikte izle", "Watch together"), 17f, muted)
        sub.gravity = Gravity.CENTER
        sub.setPadding(0, px(8), 0, 0)

        val splash = LinearLayout(this)
        splash.orientation = LinearLayout.VERTICAL
        splash.gravity = Gravity.CENTER
        splash.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(darken(accent, 0.35f), Color.parseColor("#0B0B10"))
        )
        splash.isClickable = true
        splash.layoutParams = FrameLayout.LayoutParams(-1, -1)
        for (v in listOf(logo, title, sub)) {
            v.alpha = 0f
            v.translationY = px(40).toFloat()
            splash.addView(v)
        }
        logo.scaleX = 0.5f
        logo.scaleY = 0.5f
        return splash
    }

    private fun playSplash(splash: LinearLayout, content: View) {
        content.alpha = 0f
        content.translationY = px(40).toFloat()
        val smooth = DecelerateInterpolator(2f)

        logo.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
            .setInterpolator(OvershootInterpolator(2f)).setDuration(700).start()
        splash.getChildAt(1).animate().alpha(1f).translationY(0f)
            .setInterpolator(smooth).setStartDelay(300).setDuration(600).start()
        splash.getChildAt(2).animate().alpha(1f).translationY(0f)
            .setInterpolator(smooth).setStartDelay(500).setDuration(600).start()
        splash.postDelayed({ beat(1) }, 1000)
        splash.postDelayed({
            splash.animate().translationY(-splash.height.toFloat())
                .setInterpolator(DecelerateInterpolator(1.5f)).setDuration(650)
                .withEndAction { frame.removeView(splash) }
                .start()
            content.animate().alpha(1f).translationY(0f)
                .setInterpolator(smooth).setStartDelay(150).setDuration(600).start()
        }, 2100)
    }

    private fun beat(times: Int) {
        if (times <= 0) return
        logo.animate().scaleX(1.12f).scaleY(1.12f).setStartDelay(0).setDuration(160)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                logo.animate().scaleX(1f).scaleY(1f).setDuration(200)
                    .withEndAction { beat(times - 1) }.start()
            }.start()
    }
}
