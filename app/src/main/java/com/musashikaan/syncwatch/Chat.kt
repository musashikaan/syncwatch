package com.musashikaan.syncwatch

import android.content.Context
import java.io.File

// Sohbet gecmisi ve kisayollar: uygulama ekrani ile video ustundeki panel ayni veriyi kullanir
object Chat {

    data class Msg(
        val who: String,
        val text: String? = null,
        val sticker: String? = null,     // cikartma dosyasinin yolu
        val mine: Boolean = false,
        val system: Boolean = false,      // "Ayse katildi" gibi bilgi satirlari
        val action: String? = null,       // "next": "Sonraki bolume gec" butonu gosterilir
        val alert: Boolean = false,       // panel kapaliyken de onizleme olarak goster
    )

    val log = ArrayList<Msg>()
    var unread = 0

    fun add(m: Msg) {
        log.add(m)
        while (log.size > 200) log.removeAt(0)
    }

    val ALL_EMOJIS = listOf(
        "😂", "🤣", "😭", "😱", "😍", "🥰", "😮", "🤯", "😡", "🤔", "😴", "👀",
        "👏", "🙌", "👍", "👎", "🔥", "💀", "❤️", "💔", "🍿", "🎉", "😬", "🫣",
    )
    private val DEFAULT_RECENT = listOf("😂", "😱", "🔥", "👏", "❤️")

    private fun prefs(c: Context) = c.getSharedPreferences("syncwatch", Context.MODE_PRIVATE)

    // Son kullanilan 5 emoji (en yenisi basta)
    fun recentEmojis(c: Context): List<String> {
        val s = prefs(c).getString("recentEmoji", null) ?: return DEFAULT_RECENT
        val list = s.split("\n").filter { it.isNotBlank() }
        return if (list.isEmpty()) DEFAULT_RECENT else list.take(5)
    }

    fun useEmoji(c: Context, e: String) {
        val list = (listOf(e) + recentEmojis(c).filter { it != e }).take(5)
        prefs(c).edit().putString("recentEmoji", list.joinToString("\n")).apply()
    }

    // Son kullanilan 8 cikartma (hala koleksiyonda olanlar)
    fun recentStickers(c: Context): List<File> {
        val names = prefs(c).getString("recentStickers", "")!!.split("\n").filter { it.isNotBlank() }
        val all = StickerStore.list(c).associateBy { it.name }
        return names.mapNotNull { all[it] }.take(8)
    }

    fun markSticker(c: Context, f: File) {
        val names = prefs(c).getString("recentStickers", "")!!.split("\n").filter { it.isNotBlank() && it != f.name }
        prefs(c).edit().putString("recentStickers", (listOf(f.name) + names).take(8).joinToString("\n")).apply()
    }

    // Her isme sabit bir renk (sohbette kim yazdi kolay gorulsun)
    private val COLORS = intArrayOf(
        0xFFFFB86B.toInt(), 0xFF7EE0A1.toInt(), 0xFF8FC7FF.toInt(), 0xFFFF8FB1.toInt(),
        0xFFD9A6FF.toInt(), 0xFFFFE27A.toInt(), 0xFF7FE7E7.toInt(), 0xFFFFA38F.toInt(),
    )
    fun colorOf(name: String): Int {
        var h = 0
        for (ch in name) h = h * 31 + ch.code
        return COLORS[Math.floorMod(h, COLORS.size)]
    }
}
