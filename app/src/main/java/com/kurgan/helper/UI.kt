package com.kurgan.helper

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

const val MP = ViewGroup.LayoutParams.MATCH_PARENT
const val WC = ViewGroup.LayoutParams.WRAP_CONTENT

/** Палитра: графит и янтарь, без синего. */
object C {
    val BG = Color.parseColor("#131314")
    val CARD = Color.parseColor("#1E1F21")
    val CARD2 = Color.parseColor("#2A2B2E")
    val TXT = Color.parseColor("#ECE9E4")
    val SUB = Color.parseColor("#9B9892")
    val ACC = Color.parseColor("#F0A53A")
}

fun Context.dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun rounded(color: Int, r: Float, c: Context): GradientDrawable =
    GradientDrawable().apply { setColor(color); cornerRadius = c.dp(r).toFloat() }

fun ripple(color: Int, r: Float, c: Context): Drawable =
    RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), rounded(color, r, c), null)

fun Context.tv(t: String, sp: Float, color: Int, bold: Boolean = false): TextView =
    TextView(this).apply {
        text = t
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

/** Карточка команды: тап по карточке — действие, справа «копировать» и «в избранное». */
class Row(c: Context, sc: Float) : FrameLayout(c) {
    private val card = LinearLayout(c)
    private val name = c.tv("", 14f * sc, C.ACC, true)
        .apply { typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }
    private val desc = c.tv("", 12f * sc, C.SUB)
        .apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
    private val copy = c.tv("📋", 16f * sc, C.TXT)
    private val star = c.tv("☆", 20f * sc, C.SUB)

    init {
        setPadding(0, 0, 0, c.dp(6f))
        card.orientation = LinearLayout.HORIZONTAL
        card.gravity = Gravity.CENTER_VERTICAL
        card.background = ripple(C.CARD, 12f, c)
        card.setPadding(c.dp(12f), c.dp(8f), c.dp(4f), c.dp(8f))
        val col = LinearLayout(c)
        col.orientation = LinearLayout.VERTICAL
        col.addView(name)
        col.addView(desc)
        card.addView(col, LinearLayout.LayoutParams(0, WC, 1f))
        for (b in listOf(copy, star)) {
            b.setPadding(c.dp(9f), c.dp(8f), c.dp(9f), c.dp(8f))
            card.addView(b)
        }
        addView(card, FrameLayout.LayoutParams(MP, WC))
    }

    fun bind(m: Cmd, onTap: (Cmd) -> Unit, onCopy: (Cmd) -> Unit, onFav: (Cmd) -> Unit) {
        name.text = m.name
        desc.text = m.desc
        desc.visibility = if (m.desc.isEmpty()) View.GONE else View.VISIBLE
        val f = Store.isFav(m)
        star.text = if (f) "★" else "☆"
        star.setTextColor(if (f) C.ACC else C.SUB)
        card.setOnClickListener { onTap(m) }
        copy.setOnClickListener { onCopy(m) }
        star.setOnClickListener { onFav(m) }
    }
}

/** Поиск + категории + список. Один и тот же компонент и в приложении, и в плавающем окне. */
class Browser(
    c: Context,
    private val sc: Float,
    private val favOnly: Boolean,
    private val onTap: (Cmd) -> Unit,
    private val onCopy: (Cmd) -> Unit
) : LinearLayout(c) {

    companion object {
        const val ALL = "Все"
        const val FAV = "★"
    }

    val search = EditText(c)
    private val list = ListView(c)
    private val chips = LinearLayout(c)
    private val empty = c.tv("", 13f * sc, C.SUB)
    private var cat = if (favOnly) FAV else ALL
    private var shown: List<Cmd> = emptyList()

    private val ad = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(p: Int): Any = shown[p]
        override fun getItemId(p: Int) = shown[p].id
        override fun getView(p: Int, v: View?, g: ViewGroup?): View {
            val r = (v as? Row) ?: Row(context, sc)
            r.bind(shown[p], onTap, onCopy) { Store.toggleFav(it); refresh() }
            return r
        }
    }

    init {
        orientation = LinearLayout.VERTICAL

        search.apply {
            hint = "Поиск: название или смысл"
            setHintTextColor(C.SUB)
            setTextColor(C.TXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * sc)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            background = rounded(C.CARD, 12f, c)
            setPadding(c.dp(12f), c.dp(8f), c.dp(12f), c.dp(8f))
            highlightColor = 0x55F0A53A
            setTextCursorDrawable(rounded(C.ACC, 1f, c).apply { setSize(c.dp(2f), c.dp(18f)) })
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun afterTextChanged(s: Editable?) { refresh() }
            })
        }
        addView(search, LinearLayout.LayoutParams(MP, WC).apply { bottomMargin = c.dp(6f) })

        if (!favOnly) {
            chips.orientation = LinearLayout.HORIZONTAL
            val hs = HorizontalScrollView(c)
            hs.isHorizontalScrollBarEnabled = false
            hs.addView(chips)
            addView(hs, LinearLayout.LayoutParams(MP, WC).apply { bottomMargin = c.dp(6f) })
            buildChips()
        }

        list.divider = null
        list.dividerHeight = 0
        list.selector = ColorDrawable(Color.TRANSPARENT)
        list.overScrollMode = View.OVER_SCROLL_NEVER
        list.isVerticalScrollBarEnabled = false
        list.adapter = ad
        empty.gravity = Gravity.CENTER
        val fr = FrameLayout(c)
        fr.addView(list, FrameLayout.LayoutParams(MP, MP))
        fr.addView(empty, FrameLayout.LayoutParams(MP, MP))
        addView(fr, LinearLayout.LayoutParams(MP, 0, 1f))
        refresh()
    }

    private fun buildChips() {
        val c = context
        chips.removeAllViews()
        for (n in listOf(FAV, ALL) + CATEGORIES) {
            val on = n == cat
            val t = c.tv(n, 12f * sc, if (on) C.BG else C.SUB, on)
            t.background = rounded(if (on) C.ACC else C.CARD, 16f, c)
            t.setPadding(c.dp(12f), c.dp(6f), c.dp(12f), c.dp(6f))
            t.setOnClickListener { cat = n; buildChips(); refresh() }
            chips.addView(t, LinearLayout.LayoutParams(WC, WC).apply { rightMargin = c.dp(6f) })
        }
    }

    fun refresh() {
        var src: List<Cmd> = Store.cmds
        if (cat == FAV) src = src.filter { Store.isFav(it) }
        else if (cat != ALL) src = src.filter { it.cat == cat }
        shown = Search.find(src, search.text.toString())
        ad.notifyDataSetChanged()
        empty.text = if (cat == FAV && search.text.isEmpty())
            "В избранном пока пусто.\nНажми ☆ у команды." else "Ничего не найдено"
        empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
    }
}
