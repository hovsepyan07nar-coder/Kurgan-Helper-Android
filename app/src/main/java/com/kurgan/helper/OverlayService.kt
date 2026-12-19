package com.kurgan.helper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

/** Корень панели: ловит «Назад», чтобы вернуть фокус игре. */
class Panel(c: Context, private val onBack: () -> Unit) : LinearLayout(c) {
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) onBack()
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}

class OverlayService : Service() {

    companion object {
        @Volatile var running = false
        const val STOP = "com.kurgan.helper.STOP"
        const val CH = "kh_overlay"

        fun start(c: Context) {
            running = true
            c.startForegroundService(Intent(c, OverlayService::class.java))
        }

        fun stop(c: Context) {
            running = false
            c.stopService(Intent(c, OverlayService::class.java))
        }
    }

    private lateinit var wm: WindowManager
    private lateinit var imm: InputMethodManager
    private lateinit var ctx: Context
    private val ui = Handler(Looper.getMainLooper())
    private var bubble: View? = null
    private var panel: View? = null
    private var panelLp: WindowManager.LayoutParams? = null
    private var browser: Browser? = null

    private val prefL = SharedPreferences.OnSharedPreferenceChangeListener { _, k ->
        if (k == "opacity" || k == "size" || k == "corner") rebuild()
    }

    private val sc get() = Store.size / 100f
    private val opa get() = (Store.opacity / 100f).coerceAtLeast(0.4f)

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        ctx = ContextThemeWrapper(this, R.style.AppTheme)
        Store.prefs.registerOnSharedPreferenceChangeListener(prefL)
        running = true
    }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        if (i?.action == STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startFg()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (bubble == null && panel == null) showBubble()
        return START_STICKY
    }

    override fun onDestroy() {
        Store.prefs.unregisterOnSharedPreferenceChangeListener(prefL)
        removeAll()
        running = false
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        rebuild()
    }

    // ---------- уведомление foreground-сервиса ----------

    private fun startFg() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH, "Плавающая кнопка", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, OverlayService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE
        )
        @Suppress("DEPRECATION")
        val n = Notification.Builder(this, CH)
            .setSmallIcon(android.R.drawable.ic_menu_agenda)
            .setContentTitle("Kurgan Helper")
            .setContentText("Плавающая кнопка активна")
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Выключить", stop)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }

    // ---------- окна ----------

    @Suppress("DEPRECATION")
    private fun screen(): Point {
        if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            return Point(b.width(), b.height())
        }
        val d = DisplayMetrics()
        wm.defaultDisplay.getRealMetrics(d)
        return Point(d.widthPixels, d.heightPixels)
    }

    private fun params(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun removeAll() {
        bubble?.let { runCatching { wm.removeView(it) } }
        panel?.let { runCatching { wm.removeView(it) } }
        bubble = null
        panel = null
        panelLp = null
        browser = null
    }

    private fun rebuild() {
        ui.post {
            if (panel != null) showPanel() else if (bubble != null) showBubble()
        }
    }

    private fun bubblePos(): Pair<Float, Float> {
        if (Store.fx >= 0f) return Pair(Store.fx.coerceIn(0f, 1f), Store.fy.coerceIn(0f, 1f))
        return when (Store.corner) {
            0 -> Pair(0f, 0.12f)
            1 -> Pair(1f, 0.12f)
            2 -> Pair(0f, 0.88f)
            else -> Pair(1f, 0.88f)
        }
    }

    private fun showBubble() {
        removeAll()
        val sz = dp(52f * sc)
        val s = screen()
        val (fx, fy) = bubblePos()
        val lp = params(sz, sz)
        lp.x = ((s.x - sz) * fx).toInt()
        lp.y = ((s.y - sz) * fy).toInt()

        val v = TextView(ctx).apply {
            text = "K"
            gravity = Gravity.CENTER
            setTextColor(C.BG)
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f * sc)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(C.ACC) }
            alpha = opa
        }

        var dx = 0f
        var dy = 0f
        var sx = 0
        var sy = 0
        var moved = false
        v.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    dx = e.rawX; dy = e.rawY; sx = lp.x; sy = lp.y; moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val mx = e.rawX - dx
                    val my = e.rawY - dy
                    if (abs(mx) > dp(6f) || abs(my) > dp(6f)) moved = true
                    if (moved) {
                        lp.x = (sx + mx).toInt().coerceIn(0, s.x - sz)
                        lp.y = (sy + my).toInt().coerceIn(0, s.y - sz)
                        wm.updateViewLayout(v, lp)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        Store.fx = lp.x.toFloat() / (s.x - sz)
                        Store.fy = lp.y.toFloat() / (s.y - sz)
                    } else {
                        ui.post { showPanel() }
                    }
                }
            }
            true
        }
        wm.addView(v, lp)
        bubble = v
    }

    private fun showPanel() {
        removeAll()
        val s = screen()
        val w = minOf(dp(300f * sc), (s.x * 0.92f).toInt())
        val h = minOf(dp(290f * sc), (s.y * 0.85f).toInt())

        val root = Panel(ctx) { releaseFocus() }
        root.orientation = LinearLayout.VERTICAL
        root.background = rounded(C.BG, 18f, ctx)
        root.setPadding(dp(8f), dp(6f), dp(8f), dp(8f))

        val head = LinearLayout(ctx)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(ctx.tv("Kurgan Helper", 12f * sc, C.ACC, true), LinearLayout.LayoutParams(0, WC, 1f))
        fun headBtn(t: String, f: () -> Unit) {
            val b = ctx.tv(t, 16f * sc, C.SUB)
            b.setPadding(dp(12f), dp(4f), dp(12f), dp(4f))
            b.setOnClickListener { f() }
            head.addView(b)
        }
        headBtn("—") { ui.post { showBubble() } }
        headBtn("✕") { stopSelf() }
        root.addView(head)

        val b = Browser(ctx, sc, false, { insert(it) }, { copy(it) })
        b.search.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_DOWN) focusSearch()
            false
        }
        b.search.setOnEditorActionListener { _, _, _ -> releaseFocus(); true }
        root.addView(b, LinearLayout.LayoutParams(MP, 0, 1f))

        val lp = params(w, h)
        lp.gravity = when (Store.corner) {
            0 -> Gravity.TOP or Gravity.START
            1 -> Gravity.TOP or Gravity.END
            2 -> Gravity.BOTTOM or Gravity.START
            else -> Gravity.BOTTOM or Gravity.END
        }
        lp.x = dp(8f)
        lp.y = dp(8f)

        root.alpha = 0f
        root.scaleX = 0.92f
        root.scaleY = 0.92f
        wm.addView(root, lp)
        root.animate().alpha(opa).scaleX(1f).scaleY(1f).setDuration(160).start()
        panel = root
        panelLp = lp
        browser = b
    }

    // ---------- фокус: окно по умолчанию НЕ берёт фокус, чтобы чат игры оставался активным ----------

    private fun focusSearch() {
        val lp = panelLp ?: return
        val p = panel ?: return
        val s = browser?.search ?: return
        if ((lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0) {
            lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
            wm.updateViewLayout(p, lp)
        }
        ui.postDelayed({
            s.requestFocus()
            imm.showSoftInput(s, 0)
        }, 150)
    }

    private fun releaseFocus() {
        val lp = panelLp ?: return
        val p = panel ?: return
        val s = browser?.search ?: return
        if ((lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) == 0) {
            imm.hideSoftInputFromWindow(s.windowToken, 0)
            s.clearFocus()
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            wm.updateViewLayout(p, lp)
        }
    }

    // ---------- действия ----------

    private fun toast(s: String) = Toast.makeText(applicationContext, s, Toast.LENGTH_SHORT).show()

    private fun clip(t: String) {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("cmd", t))
    }

    private fun copy(c: Cmd) {
        clip(c.insert)
        toast("Скопировано: ${c.insert}")
    }

    private fun insert(c: Cmd) {
        clip(c.insert)
        releaseFocus()
        if (Store.collapse) showBubble()
        if (!PasteService.enabled()) {
            toast("Скопировано: ${c.insert} — вставь в чат")
            return
        }
        ui.postDelayed({
            val ok = PasteService.insertOrQueue(c.insert)
            toast(if (ok) "Вставлено: ${c.insert}" else "Открой поле чата — вставлю ${c.insert}")
        }, 200)
    }
}
