package com.kurgan.helper

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var content: FrameLayout
    private lateinit var addBtn: TextView
    private lateinit var cmdB: Browser
    private lateinit var favB: Browser
    private lateinit var setV: View
    private val tabs = ArrayList<TextView>()
    private var refreshStatus: () -> Unit = {}
    private var updating = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Store.init(this)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(C.BG)
        root.fitsSystemWindows = true
        root.isFocusableInTouchMode = true

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.setPadding(dp(16f), dp(10f), dp(8f), dp(6f))
        head.addView(tv("Kurgan Helper", 20f, C.TXT, true), LinearLayout.LayoutParams(0, WC, 1f))
        addBtn = tv("＋", 26f, C.ACC, true)
        addBtn.setPadding(dp(14f), 0, dp(14f), 0)
        addBtn.setOnClickListener { edit(null) }
        head.addView(addBtn)
        root.addView(head)

        cmdB = Browser(this, 1f, false, { edit(it) }, { copy(it) })
        favB = Browser(this, 1f, true, { edit(it) }, { copy(it) })
        for (v in listOf<View>(cmdB, favB)) v.setPadding(dp(12f), 0, dp(12f), 0)
        setV = settings()

        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(MP, 0, 1f))

        val bar = LinearLayout(this)
        bar.setBackgroundColor(C.CARD)
        listOf("Команды", "★ Избранное", "Настройки").forEachIndexed { i, n ->
            val t = tv(n, 14f, C.SUB, true)
            t.gravity = Gravity.CENTER
            t.setPadding(0, dp(14f), 0, dp(14f))
            t.setOnClickListener { show(i) }
            tabs.add(t)
            bar.addView(t, LinearLayout.LayoutParams(0, WC, 1f))
        }
        root.addView(bar)
        setContentView(root)
        show(0)

        if (Store.autostart && Settings.canDrawOverlays(this) && !OverlayService.running) {
            OverlayService.start(this)
        }
    }

    override fun onResume() {
        super.onResume()
        cmdB.refresh()
        favB.refresh()
        refreshStatus()
    }

    private fun show(i: Int) {
        content.removeAllViews()
        val v: View = when (i) { 0 -> cmdB; 1 -> favB; else -> setV }
        content.addView(v, FrameLayout.LayoutParams(MP, MP))
        cmdB.refresh()
        favB.refresh()
        addBtn.visibility = if (i == 0) View.VISIBLE else View.INVISIBLE
        tabs.forEachIndexed { k, t -> t.setTextColor(if (k == i) C.ACC else C.SUB) }
        refreshStatus()
    }

    // ---------- команды: добавить / изменить / удалить ----------

    private fun edit(c: Cmd?) {
        val m = c ?: Cmd(0L, "", "", "", CATEGORIES[0])
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20f), dp(8f), dp(20f), 0)
        fun field(h: String, v: String): EditText {
            val e = EditText(this)
            e.hint = h
            e.setText(v)
            box.addView(e)
            return e
        }
        val fName = field("Команда, например /park", m.name)
        val fIns = field(
            "Что вставлять в чат (пусто — сама команда)",
            if (m.insert == Store.deriveInsert(m.name)) "" else m.insert
        )
        val fDesc = field("Описание", m.desc)
        val sp = Spinner(this)
        sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, CATEGORIES)
        sp.setSelection(maxOf(0, CATEGORIES.indexOf(m.cat)))
        box.addView(sp)
        val sv = ScrollView(this)
        sv.addView(box)

        val dlg = AlertDialog.Builder(this, R.style.Dlg)
            .setTitle(if (c == null) "Новая команда" else "Редактировать")
            .setView(sv)
            .setPositiveButton("Сохранить") { _, _ ->
                val n = fName.text.toString().trim()
                if (n.isEmpty()) {
                    toast("Название не может быть пустым")
                } else {
                    m.name = n
                    m.insert = fIns.text.toString().trim().ifEmpty { Store.deriveInsert(n) }
                    m.desc = fDesc.text.toString().trim()
                    m.cat = CATEGORIES[sp.selectedItemPosition]
                    Store.upsert(m)
                    cmdB.refresh()
                    favB.refresh()
                }
            }
            .setNegativeButton("Отмена", null)
        if (c != null) {
            dlg.setNeutralButton("Удалить") { _, _ ->
                Store.remove(c)
                cmdB.refresh()
                favB.refresh()
            }
        }
        dlg.show()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun copy(c: Cmd) {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("cmd", c.insert))
        toast("Скопировано: ${c.insert}")
    }

    // ---------- настройки ----------

    private fun settings(): View {
        val sv = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(14f), dp(4f), dp(14f), dp(24f))
        sv.addView(col)

        fun card(title: String): LinearLayout {
            val c = LinearLayout(this)
            c.orientation = LinearLayout.VERTICAL
            c.background = rounded(C.CARD, 14f, this)
            c.setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            c.addView(tv(title, 15f, C.ACC, true))
            col.addView(c, LinearLayout.LayoutParams(MP, WC).apply { topMargin = dp(10f) })
            return c
        }

        // 1. Разрешения
        val c1 = card("Разрешения")
        val ovT = tv("", 13f, C.TXT)
        val acT = tv("", 13f, C.TXT)
        ovT.setPadding(0, dp(6f), 0, 0)
        acT.setPadding(0, dp(10f), 0, 0)
        c1.addView(ovT)
        btn(c1, "Выдать «Поверх других приложений»") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        c1.addView(acT)
        btn(c1, "Включить вставку в чат") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        c1.addView(
            tv(
                "Открой «Специальные возможности» → Kurgan Helper → включить. Если пункт серый " +
                    "(Android 13+): Настройки → Приложения → Kurgan Helper → ⋮ → «Разрешить ограниченные настройки».",
                12f, C.SUB
            )
        )

        // 2. Плавающая кнопка
        val c2 = card("Плавающая кнопка")
        val overlaySw = Switch(this)
        overlaySw.text = "Показывать поверх игры"
        overlaySw.setTextColor(C.TXT)
        overlaySw.setPadding(0, dp(8f), 0, dp(8f))
        overlaySw.setOnCheckedChangeListener { _, on ->
            if (!updating && !toggleOverlay(on)) {
                updating = true
                overlaySw.isChecked = false
                updating = false
            }
        }
        c2.addView(overlaySw)
        c2.addView(sw("Запускать при открытии приложения", Store.autostart) { Store.autostart = it })
        c2.addView(sw("Сворачивать в кнопку после вставки", Store.collapse) { Store.collapse = it })

        // 3. Внешний вид
        val c3 = card("Внешний вид")
        seek(c3, "Прозрачность", 40, 100, Store.opacity, "%") { Store.opacity = it }
        seek(c3, "Размер", 80, 150, Store.size, "%") { Store.size = it }
        val pl = tv("Положение окна", 14f, C.TXT)
        pl.setPadding(0, dp(12f), 0, dp(6f))
        c3.addView(pl)
        val row = LinearLayout(this)
        val cs = ArrayList<TextView>()
        fun paint(x: TextView, on: Boolean) {
            x.background = rounded(if (on) C.ACC else C.CARD2, 10f, this)
            x.setTextColor(if (on) C.BG else C.SUB)
        }
        listOf("↖", "↗", "↙", "↘").forEachIndexed { i, s ->
            val t = tv(s, 20f, C.SUB, true)
            t.gravity = Gravity.CENTER
            t.setPadding(0, dp(8f), 0, dp(8f))
            t.setOnClickListener {
                Store.fx = -1f
                Store.fy = -1f
                Store.corner = i
                cs.forEachIndexed { k, x -> paint(x, k == i) }
            }
            cs.add(t)
            row.addView(t, LinearLayout.LayoutParams(0, WC, 1f).apply { rightMargin = dp(4f) })
        }
        cs.forEachIndexed { k, x -> paint(x, k == Store.corner) }
        c3.addView(row)
        c3.addView(tv("Кнопку можно перетаскивать пальцем в любое место экрана.", 12f, C.SUB).apply {
            setPadding(0, dp(8f), 0, 0)
        })

        // 4. Команды
        val c4 = card("Команды")
        c4.addView(tv("Добавить: «＋» на вкладке «Команды». Изменить или удалить: тап по карточке.", 12f, C.SUB))
        btn(c4, "Сбросить список к стандартному") {
            AlertDialog.Builder(this, R.style.Dlg)
                .setMessage("Свои команды и избранное будут сброшены. Продолжить?")
                .setPositiveButton("Сбросить") { _, _ ->
                    Store.reset()
                    cmdB.refresh()
                    favB.refresh()
                }
                .setNegativeButton("Отмена", null)
                .show()
        }

        refreshStatus = {
            ovT.text = if (Settings.canDrawOverlays(this)) "✅ Поверх других приложений: разрешено"
            else "⚠️ Поверх других приложений: нужно разрешить"
            acT.text = if (PasteService.enabled()) "✅ Вставка в чат: включена"
            else "⚠️ Вставка в чат: выключена (команда будет только копироваться)"
            updating = true
            overlaySw.isChecked = OverlayService.running
            updating = false
        }
        return sv
    }

    private fun toggleOverlay(on: Boolean): Boolean {
        if (on) {
            if (!Settings.canDrawOverlays(this)) {
                toast("Сначала выдай разрешение «Поверх других приложений»")
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                return false
            }
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
            OverlayService.start(this)
        } else {
            OverlayService.stop(this)
        }
        return true
    }

    private fun btn(p: LinearLayout, t: String, f: () -> Unit) {
        val b = tv(t, 14f, C.ACC, true)
        b.gravity = Gravity.CENTER
        b.background = ripple(C.CARD2, 10f, this)
        b.setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
        b.setOnClickListener { f() }
        p.addView(b, LinearLayout.LayoutParams(MP, WC).apply { topMargin = dp(8f); bottomMargin = dp(4f) })
    }

    private fun sw(t: String, on: Boolean, f: (Boolean) -> Unit): Switch {
        val s = Switch(this)
        s.text = t
        s.setTextColor(C.TXT)
        s.isChecked = on
        s.setPadding(0, dp(8f), 0, dp(8f))
        s.setOnCheckedChangeListener { _, v -> f(v) }
        return s
    }

    private fun seek(p: LinearLayout, label: String, min: Int, max: Int, cur: Int, unit: String, onSet: (Int) -> Unit) {
        val t = tv("$label: $cur$unit", 14f, C.TXT)
        t.setPadding(0, dp(10f), 0, 0)
        val s = SeekBar(this)
        s.max = max - min
        s.progress = cur - min
        s.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, pr: Int, user: Boolean) {
                t.text = "$label: ${pr + min}$unit"
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) { onSet(sb.progress + min) }
        })
        p.addView(t)
        p.addView(s)
    }
}
