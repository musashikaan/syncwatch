package com.musashikaan.syncwatch

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.animation.AccelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import kotlin.math.abs
import kotlin.random.Random

// Video uygulamasinin ustunde: suruklenebilir sohbet balonu (okunmamis rozeti + kisa onizleme)
// ve ona dokununca acilan sohbet paneli (yatayda sagdan, dikeyde alttan).
class Overlay(private val service: SyncService) {

    private val wm = service.getSystemService(WindowManager::class.java)
    private val prefs = service.getSharedPreferences("syncwatch", 0)
    private val ui = Handler(Looper.getMainLooper())
    private val dp: Float get() = service.resources.displayMetrics.density
    private fun px(v: Int) = (v * dp).toInt()
    private fun screenW() = service.resources.displayMetrics.widthPixels
    private fun screenH() = service.resources.displayMetrics.heightPixels
    private fun isLandscape() = screenW() > screenH()

    // balon
    private var bubble: FrameLayout? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var badge: TextView? = null
    private var peekView: View? = null
    private var peekHide: Runnable? = null

    // panel
    private var panel: View? = null
    private var panelW = 0
    private var logBox: LinearLayout? = null
    private var logScroll: ScrollView? = null
    private var popBox: ScrollView? = null
    private var popMode = 0            // 0 kapali, 1 emojiler, 2 cikartmalar
    private var recentRow: LinearLayout? = null
    private var closedAt = 0L

    fun can(): Boolean = Settings.canDrawOverlays(service)

    private fun accent(): Int = try {
        Color.parseColor(prefs.getString("accent", "#5B5BF0"))
    } catch (e: Exception) { Color.parseColor("#5B5BF0") }

    private fun params(w: Int, h: Int, flags: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT
    )

    private fun safeRemove(v: View?) {
        if (v == null) return
        try { wm.removeView(v) } catch (_: Exception) {}
    }

    private fun roundBg(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = px(radius).toFloat()
    }

    private fun tv(t: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) = TextView(service).apply {
        text = t
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    // ================= Balon =================
    fun showBubble() {
        if (!can() || bubble != null) return
        val size = px(60)
        val wrap = FrameLayout(service)
        val b = tv("💬", 22f)
        b.gravity = Gravity.CENTER
        b.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(accent())
            setStroke(px(2), Color.WHITE)
        }
        wrap.addView(b, FrameLayout.LayoutParams(px(52), px(52), Gravity.CENTER))
        val bd = tv("", 11f, bold = true)
        bd.gravity = Gravity.CENTER
        bd.background = roundBg(Color.parseColor("#E50914"), 10)
        bd.setPadding(px(6), 0, px(6), 0)
        bd.minWidth = px(20)
        bd.visibility = View.GONE
        wrap.addView(bd, FrameLayout.LayoutParams(-2, px(20), Gravity.TOP or Gravity.END))
        badge = bd
        wrap.alpha = 0.95f

        val p = params(size, size, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        p.gravity = Gravity.TOP or Gravity.START
        p.x = prefs.getInt("bubbleX", screenW() - size - px(6)).coerceIn(0, maxOf(0, screenW() - size))
        p.y = prefs.getInt("bubbleY", px(180)).coerceIn(0, maxOf(0, screenH() - size))

        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        wrap.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = p.x; startY = p.y; moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (abs(dx) > px(6) || abs(dy) > px(6)) moved = true
                    if (moved) {
                        p.x = (startX + dx.toInt()).coerceIn(0, maxOf(0, screenW() - size))
                        p.y = (startY + dy.toInt()).coerceIn(0, maxOf(0, screenH() - size))
                        try { wm.updateViewLayout(wrap, p) } catch (_: Exception) {}
                        peekView?.let { safeRemove(it); peekView = null }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        // En yakin kenara yapis
                        p.x = if (p.x + size / 2 < screenW() / 2) px(4) else screenW() - size - px(4)
                        try { wm.updateViewLayout(wrap, p) } catch (_: Exception) {}
                        prefs.edit().putInt("bubbleX", p.x).putInt("bubbleY", p.y).apply()
                    } else togglePanel()
                }
            }
            true
        }
        try { wm.addView(wrap, p); bubble = wrap; bubbleParams = p } catch (_: Exception) {}
        updateBadge()
    }

    private fun updateBadge() {
        val bd = badge ?: return
        val n = Chat.unread
        bd.text = if (n > 9) "9+" else n.toString()
        bd.visibility = if (n > 0) View.VISIBLE else View.GONE
    }

    // Balonun yaninda tek bir onizleme: yeni mesaj gelince eskisinin yerini alir
    private fun peek(text: String?, sticker: Bitmap?) {
        val bp = bubbleParams ?: return
        peekView?.let { safeRemove(it) }
        peekHide?.let { ui.removeCallbacks(it) }

        val v: View
        val w: Int
        val h: Int
        if (sticker != null) {
            v = ImageView(service).apply { setImageBitmap(sticker); scaleType = ImageView.ScaleType.FIT_CENTER }
            w = px(96); h = px(96)
        } else {
            val t = tv(text ?: "", 14f)
            t.maxLines = 2
            t.ellipsize = TextUtils.TruncateAt.END
            t.maxWidth = px(250)
            t.background = roundBg(Color.argb(225, 0, 0, 0), 14)
            t.setPadding(px(12), px(7), px(12), px(7))
            t.measure(
                View.MeasureSpec.makeMeasureSpec(px(250), View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            v = t; w = t.measuredWidth; h = t.measuredHeight
        }
        val p = params(w, h,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        p.gravity = Gravity.TOP or Gravity.START
        val onRight = bp.x > screenW() / 2
        p.x = (if (onRight) bp.x - w - px(6) else bp.x + px(66)).coerceIn(0, maxOf(0, screenW() - w))
        p.y = (bp.y + px(30) - h / 2).coerceIn(0, maxOf(0, screenH() - h))
        v.alpha = 0f
        try { wm.addView(v, p) } catch (_: Exception) { return }
        peekView = v
        v.animate().alpha(1f).setDuration(200).start()
        val hide = Runnable {
            v.animate().alpha(0f).setDuration(350).withEndAction {
                safeRemove(v)
                if (peekView === v) peekView = null
            }.start()
        }
        peekHide = hide
        ui.postDelayed(hide, if (sticker != null) 2800L else 4500L)
    }

    // Yeni sohbet satiri: panel aciksa ekle, kapaliysa rozet + onizleme
    fun onMessage(m: Chat.Msg) {
        if (!can()) return
        if (panel != null) { appendLog(m); return }
        if ((m.system && !m.alert) || m.mine) return
        Chat.unread++
        updateBadge()
        val bmp = m.sticker?.let { StickerStore.load(File(it)) }
        peek(if (bmp == null) "${m.who}: ${m.text ?: ""}" else null, bmp)
    }

    // Uygulama ekrani acikken: sadece panel de aciksa ona ekle
    fun onMessageIfOpen(m: Chat.Msg) { if (panel != null) appendLog(m) }

    // Tepki: emoji (ve gonderenin adi) alttan suzulur, her seferinde farkli yerde
    fun floatEmoji(e: String, who: String? = null) {
        if (!can()) return
        val box = LinearLayout(service)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER_HORIZONTAL
        box.addView(tv(e, 56f))
        if (!who.isNullOrBlank()) {
            val n = tv(who, 12f, bold = true)
            n.background = roundBg(Color.argb(150, 0, 0, 0), 8)
            n.setPadding(px(6), px(1), px(6), px(1))
            box.addView(n)
        }
        val p = params(-2, -2,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        p.gravity = Gravity.BOTTOM or Gravity.START
        p.x = (screenW() * (0.15f + Random.nextFloat() * 0.6f)).toInt()
        p.y = px(90)
        box.alpha = 0f
        box.translationY = px(60).toFloat()
        try { wm.addView(box, p) } catch (_: Exception) { return }
        box.animate().alpha(1f).translationY(0f).setInterpolator(OvershootInterpolator()).setDuration(450)
            .withEndAction {
                box.animate().alpha(0f).translationY(-px(140).toFloat()).setStartDelay(600).setDuration(800)
                    .setInterpolator(AccelerateInterpolator())
                    .withEndAction { safeRemove(box) }.start()
            }.start()
    }

    // ================= Panel =================
    fun togglePanel() {
        if (panel != null) hidePanel()
        else if (SystemClock.uptimeMillis() - closedAt > 350) showPanel()   // disari dokunma balona denk geldiyse tekrar acma
    }

    fun hidePanel() {
        if (panel == null) return
        safeRemove(panel)
        panel = null; logBox = null; logScroll = null; popBox = null; recentRow = null; popMode = 0
        closedAt = SystemClock.uptimeMillis()
    }

    private fun showPanel() {
        if (!can()) return
        Chat.unread = 0
        updateBadge()
        peekView?.let { safeRemove(it); peekView = null }

        val land = isLandscape()
        panelW = if (land) maxOf(px(300), (screenW() * 0.38f).toInt()).coerceAtMost(screenW()) else screenW()
        val r = px(20).toFloat()

        // Geri tusu paneli kapatsin
        val root = object : LinearLayout(service) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (event.action == KeyEvent.ACTION_UP) hidePanel()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }
        root.orientation = LinearLayout.VERTICAL
        root.background = GradientDrawable().apply {
            setColor(Color.argb(244, 16, 16, 24))
            cornerRadii = if (land) floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
                          else floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }
        // Panelin disina dokununca kapan (dokunma alttaki uygulamaya da gider)
        root.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_OUTSIDE) { hidePanel(); true } else false
        }

        // --- Baslik ---
        val header = LinearLayout(service)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(px(16), px(10), px(8), px(8))
        header.addView(tv("💬  " + L.t("Sohbet", "Chat"), 16f, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        val others = SyncService.others()
        if (others.isNotEmpty()) {
            val who = tv("${others.size + 1} " + L.t("kişi", "people"), 12f, Color.parseColor("#A9A9BD"))
            who.setPadding(0, 0, px(10), 0)
            header.addView(who)
        }
        val cd = tv("3·2·1", 13f, bold = true)
        cd.background = roundBg(accent(), 12)
        cd.setPadding(px(12), px(6), px(12), px(6))
        cd.setOnClickListener { service.startCountdown(); hidePanel() }
        header.addView(cd)
        val close = tv("✕", 18f)
        close.setPadding(px(16), px(4), px(10), px(4))
        close.setOnClickListener { hidePanel() }
        header.addView(close)
        root.addView(header)

        // --- Mesaj gecmisi ---
        val scroll = ScrollView(service)
        scroll.isFillViewport = true
        val lb = LinearLayout(service)
        lb.orientation = LinearLayout.VERTICAL
        lb.setPadding(px(12), px(4), px(12), px(8))
        scroll.addView(lb)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        logBox = lb; logScroll = scroll
        if (Chat.log.isEmpty()) {
            appendLog(Chat.Msg("", L.t("Henüz mesaj yok. İlk mesajı sen yaz 👋", "No messages yet. Say hi 👋"), system = true))
        } else {
            for (m in Chat.log.takeLast(100)) appendLog(m, scrollDown = false)
        }
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }

        // --- Emoji / cikartma listesi (butona basinca acilir) ---
        val pop = ScrollView(service)
        pop.visibility = View.GONE
        pop.background = roundBg(Color.argb(255, 26, 26, 37), 14)
        pop.setPadding(px(8), px(8), px(8), px(8))
        root.addView(pop, LinearLayout.LayoutParams(-1, px(if (land) 170 else 210)).apply {
            marginStart = px(8); marginEnd = px(8); bottomMargin = px(6)
        })
        popBox = pop

        // --- Arac satiri: son 5 emoji | tum emojiler | cikartmalar ---
        val tools = LinearLayout(service)
        tools.orientation = LinearLayout.HORIZONTAL
        tools.gravity = Gravity.CENTER_VERTICAL
        tools.setPadding(px(8), 0, px(8), 0)
        val rr = LinearLayout(service)
        rr.orientation = LinearLayout.HORIZONTAL
        recentRow = rr
        val hs = HorizontalScrollView(service)
        hs.isHorizontalScrollBarEnabled = false
        hs.addView(rr)
        tools.addView(hs, LinearLayout.LayoutParams(0, -2, 1f))
        renderRecent()
        val sep = View(service)
        sep.setBackgroundColor(Color.argb(40, 255, 255, 255))
        tools.addView(sep, LinearLayout.LayoutParams(px(1), px(22)).apply { marginStart = px(4); marginEnd = px(4) })
        tools.addView(toolButton("😀") { togglePop(1) })
        tools.addView(toolButton("🖼️") { togglePop(2) })
        root.addView(tools)

        // --- Mesaj yazma ---
        val inputRow = LinearLayout(service)
        inputRow.orientation = LinearLayout.HORIZONTAL
        inputRow.gravity = Gravity.CENTER_VERTICAL
        inputRow.setPadding(px(10), px(4), px(10), px(12))
        val input = EditText(service)
        input.hint = L.t("Mesaj yaz...", "Type a message...")
        input.textSize = 15f
        input.setTextColor(Color.WHITE)
        input.setHintTextColor(Color.parseColor("#77777F"))
        input.background = roundBg(Color.argb(255, 13, 13, 20), 14)
        input.setPadding(px(14), px(10), px(14), px(10))
        input.isSingleLine = true
        input.imeOptions = EditorInfo.IME_ACTION_SEND
        input.setOnFocusChangeListener { _, has -> if (has) closePop() }
        fun doSend() {
            val t = input.text.toString().trim()
            if (t.isNotEmpty()) { service.sendChat(t); input.setText("") }
        }
        input.setOnEditorActionListener { _, _, _ -> doSend(); true }
        inputRow.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        val send = tv("➤", 18f)
        send.gravity = Gravity.CENTER
        send.background = roundBg(accent(), 14)
        send.setOnClickListener { doSend() }
        inputRow.addView(send, LinearLayout.LayoutParams(px(46), px(44)).apply { marginStart = px(8) })
        root.addView(inputRow)

        // Pencere: yatayda sag kenarda tam boy, dikeyde altta ekranin yarisi
        val p = if (land) params(panelW, WindowManager.LayoutParams.MATCH_PARENT, PANEL_FLAGS)
                else params(WindowManager.LayoutParams.MATCH_PARENT, (screenH() * 0.55f).toInt(), PANEL_FLAGS)
        p.gravity = if (land) Gravity.END or Gravity.TOP else Gravity.BOTTOM
        p.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
        root.translationX = if (land) panelW.toFloat() else 0f
        root.translationY = if (land) 0f else px(80).toFloat()
        root.alpha = 0f
        try { wm.addView(root, p); panel = root } catch (_: Exception) { return }
        root.animate().translationX(0f).translationY(0f).alpha(1f).setDuration(220).start()
    }

    private val PANEL_FLAGS = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
        WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH

    private fun toolButton(t: String, onClick: () -> Unit): TextView {
        val b = tv(t, 21f)
        b.gravity = Gravity.CENTER
        b.setPadding(px(8), px(6), px(8), px(6))
        b.setOnClickListener { onClick() }
        return b
    }

    private fun renderRecent() {
        val rr = recentRow ?: return
        rr.removeAllViews()
        for (e in Chat.recentEmojis(service)) rr.addView(toolButton(e) { sendEmoji(e) })
    }

    private fun sendEmoji(e: String) {
        service.sendReact(e)
        renderRecent()
        closePop()
    }

    private fun closePop() {
        popMode = 0
        popBox?.visibility = View.GONE
    }

    private fun togglePop(mode: Int) {
        val pop = popBox ?: return
        if (popMode == mode) { closePop(); return }
        popMode = mode
        pop.removeAllViews()
        pop.addView(if (mode == 1) emojiGrid() else stickerList())
        pop.visibility = View.VISIBLE
        pop.scrollTo(0, 0)
    }

    private fun grid(cellDp: Int): GridLayout {
        val g = GridLayout(service)
        g.columnCount = maxOf(3, (panelW - px(40)) / px(cellDp))
        return g
    }

    private fun emojiGrid(): View {
        val g = grid(46)
        for (e in Chat.ALL_EMOJIS) {
            val t = tv(e, 24f)
            t.gravity = Gravity.CENTER
            t.setOnClickListener { sendEmoji(e) }
            g.addView(t, GridLayout.LayoutParams().apply { width = px(44); height = px(44) })
        }
        return g
    }

    private fun section(t: String) = tv(t, 12f, Color.parseColor("#A9A9BD")).apply { setPadding(px(4), px(4), 0, px(6)) }

    private fun stickerTile(f: File, deletable: Boolean): View {
        val iv = ImageView(service)
        iv.setImageBitmap(StickerStore.load(f))
        iv.scaleType = ImageView.ScaleType.FIT_CENTER
        iv.background = roundBg(Color.argb(16, 255, 255, 255), 10)
        iv.setPadding(px(4), px(4), px(4), px(4))
        iv.setOnClickListener { service.sendSticker(f); closePop() }
        if (deletable) iv.setOnLongClickListener {
            StickerStore.delete(f)
            togglePop(2); togglePop(2)       // listeyi yenile
            true
        }
        return iv
    }

    private fun cellParams() = GridLayout.LayoutParams().apply {
        width = px(64); height = px(64); setMargins(px(3), px(3), px(3), px(3))
    }

    private fun stickerList(): View {
        val col = LinearLayout(service)
        col.orientation = LinearLayout.VERTICAL
        val recent = Chat.recentStickers(service)
        if (recent.isNotEmpty()) {
            col.addView(section(L.t("Son kullanılanlar", "Recently used")))
            val g = grid(70)
            for (f in recent) g.addView(stickerTile(f, false), cellParams())
            col.addView(g)
        }
        col.addView(section(L.t("Tümü · silmek için basılı tut", "All · long press to delete")))
        val g = grid(70)
        val add = tv("+", 28f, Color.parseColor("#C9C9D9"))
        add.gravity = Gravity.CENTER
        add.background = roundBg(Color.argb(16, 255, 255, 255), 10)
        add.setOnClickListener {
            // Galeriden secim icin uygulama acilir
            hidePanel()
            val i = Intent(service, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("addSticker", true)
            try { service.startActivity(i) } catch (_: Exception) {}
        }
        g.addView(add, cellParams())
        for (f in StickerStore.list(service)) g.addView(stickerTile(f, true), cellParams())
        col.addView(g)
        return col
    }

    // Bir sohbet satiri
    private fun appendLog(m: Chat.Msg, scrollDown: Boolean = true) {
        val lb = logBox ?: return
        val v: View
        val lp = LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(6) }
        if (m.system) {
            val t = tv(m.text ?: "", 12f, Color.parseColor(if (m.alert) "#F5A623" else "#9A9AAF"))
            t.gravity = Gravity.CENTER
            if (m.action == "next") {
                // "Sonraki bolume gec" butonu
                val col = LinearLayout(service)
                col.orientation = LinearLayout.VERTICAL
                col.gravity = Gravity.CENTER_HORIZONTAL
                col.addView(t)
                val b = tv("⏭  " + L.t("Sonraki bölüme geç", "Go to next episode"), 13f, bold = true)
                b.background = roundBg(Color.parseColor("#F5A623"), 12)
                b.setPadding(px(14), px(7), px(14), px(7))
                b.setOnClickListener { service.skipToNext(); b.alpha = 0.5f }
                col.addView(b, LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(6) })
                v = col
            } else v = t
            lp.gravity = Gravity.CENTER_HORIZONTAL
        } else {
            val b = LinearLayout(service)
            b.orientation = LinearLayout.VERTICAL
            val sticker = m.sticker?.let { StickerStore.load(File(it)) }
            if (sticker == null) {
                b.background = roundBg(if (m.mine) accent() else Color.argb(26, 255, 255, 255), 14)
                b.setPadding(px(10), px(6), px(10), px(7))
            }
            if (!m.mine) {
                val n = tv(m.who, 11f, Chat.colorOf(m.who), bold = true)
                if (sticker != null) n.setPadding(px(4), 0, 0, px(2))
                b.addView(n)
            }
            if (sticker != null) {
                val iv = ImageView(service)
                iv.setImageBitmap(sticker)
                iv.scaleType = ImageView.ScaleType.FIT_CENTER
                iv.adjustViewBounds = true
                b.addView(iv, LinearLayout.LayoutParams(px(110), px(110)))
            } else {
                val t = tv(m.text ?: "", 15f)
                t.maxWidth = (panelW * 0.72f).toInt()
                b.addView(t)
            }
            v = b
            lp.gravity = if (m.mine) Gravity.END else Gravity.START
        }
        lb.addView(v, lp)
        while (lb.childCount > 150) lb.removeViewAt(0)
        if (scrollDown) logScroll?.let { s -> s.post { s.fullScroll(View.FOCUS_DOWN) } }
    }

    // Ekran donunce (yatay/dikey) paneli ve balonu yeni boyuta gore yerlestir
    fun onConfigChanged() {
        val wasOpen = panel != null
        hidePanel()
        closedAt = 0L
        bubbleParams?.let { p ->
            val size = px(60)
            p.x = if (p.x > screenH() / 2) screenW() - size - px(4) else px(4)   // eski genislige gore hangi kenardaydi
            p.y = p.y.coerceIn(0, maxOf(0, screenH() - size))
            try { wm.updateViewLayout(bubble, p) } catch (_: Exception) {}
        }
        if (wasOpen) showPanel()
    }

    fun destroy() {
        hidePanel()
        peekView?.let { safeRemove(it) }
        peekView = null
        safeRemove(bubble)
        bubble = null
        bubbleParams = null
        badge = null
    }
}
