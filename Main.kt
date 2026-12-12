package com.floattext

import android.animation.*
import android.app.*
import android.app.Activity
import android.content.Intent
import android.graphics.*
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.style.ImageSpan
import android.util.TypedValue
import android.view.*
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 40, 40, 40) }
        val sv = ScrollView(this).apply { addView(root) }
        val et = EditText(this).apply { setText("{img} Oi"); hint = "Texto ({img} = imagem)" }
        root.addView(et)
        fun bar(label: String, mx: Int, df: Int): SeekBar {
            root.addView(TextView(this).apply { text = label })
            return SeekBar(this).apply { max = mx; progress = df; root.addView(this) }
        }
        val size = bar("Tamanho", 150, 40)
        val alpha = bar("Opacidade", 100, 100)
        val rot = bar("Rotação (graus)", 360, 0)
        val sp = bar("Espaçamento", 50, 0)
        val anim = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("Sem animação", "Pulsar", "Flutuar", "Arco-íris"))
        }
        root.addView(anim)
        val ghost = CheckBox(this).apply { text = "Modo fantasma (toque passa através)" }
        ghost.setOnCheckedChangeListener { _, c -> svc(Intent("GHOST").putExtra("g", c)) }
        root.addView(ghost)
        root.addView(Button(this).apply {
            text = "Escolher imagem (usada em {img})"
            setOnClickListener { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 7) }
        })
        root.addView(Button(this).apply {
            text = "ADICIONAR"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                    return@setOnClickListener
                }
                svc(Intent("ADD").putExtra("t", et.text.toString()).putExtra("s", size.progress.toFloat())
                    .putExtra("a", alpha.progress / 100f).putExtra("r", rot.progress.toFloat())
                    .putExtra("sp", sp.progress.toFloat()).putExtra("an", anim.selectedItemPosition))
            }
        })
        root.addView(Button(this).apply { text = "Limpar tudo"; setOnClickListener { svc(Intent("CLEAR")) } })
        setContentView(sv)
    }

    private fun svc(i: Intent) { startForegroundService(i.setClass(this, OverlayService::class.java)) }

    @Deprecated("ok")
    override fun onActivityResult(rq: Int, rs: Int, d: Intent?) {
        val u = d?.data ?: return
        if (rq == 7) {
            val o = BitmapFactory.Options().apply { inSampleSize = 2 }
            val bm = contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) } ?: return
            val h = 256; val w = h * bm.width / bm.height
            OverlayService.bmp = android.graphics.Bitmap.createScaledBitmap(bm, w, h, true)
            Toast.makeText(this, "Imagem definida", Toast.LENGTH_SHORT).show()
        }
    }
}

class OverlayService : Service() {
    companion object { var bmp: Bitmap? = null }
    private lateinit var wm: WindowManager
    private val views = mutableListOf<View>()
    private var ghost = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("o", "Overlay", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "o").setContentTitle("Texto flutuante ativo")
            .setSmallIcon(android.R.drawable.ic_menu_edit).build())
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        i ?: return START_NOT_STICKY
        when (i.action) {
            "ADD" -> add(i)
            "GHOST" -> { ghost = i.getBooleanExtra("g", false); views.forEach { upd(it) } }
            "CLEAR" -> { views.forEach { (it.tag as? Animator)?.cancel(); wm.removeView(it) }; views.clear() }
        }
        return START_NOT_STICKY
    }

    private fun flags() = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
        (if (ghost) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0)

    private fun upd(v: View) {
        val lp = v.layoutParams as WindowManager.LayoutParams
        lp.flags = flags(); wm.updateViewLayout(v, lp)
    }

    private fun add(i: Intent) {
        val sz = i.getFloatExtra("s", 40f)
        val an = i.getIntExtra("an", 0)
        val px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sz, resources.displayMetrics)
        val s = SpannableStringBuilder()
        (i.getStringExtra("t") ?: "").split("{img}").forEachIndexed { n, part ->
            if (n > 0) bmp?.let { b ->
                val h = (px * 1.2f).toInt(); val w = h * b.width / b.height
                s.append(" ")
                s.setSpan(ImageSpan(BitmapDrawable(resources, b).apply { setBounds(0, 0, w, h) }), s.length - 1, s.length, 0)
            }
            s.append(part)
        }
        val tv = TextView(this).apply {
            text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, sz)
            letterSpacing = i.getFloatExtra("sp", 0f) / 100f
            alpha = i.getFloatExtra("a", 1f); rotation = i.getFloatExtra("r", 0f)
            setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            setShadowLayer(6f, 0f, 0f, Color.BLACK)
        }
        val lp = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags(), PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = 100; y = 300 + views.size * 150 }
        var dx = 0f; var dy = 0f; var sx = 0; var sy = 0
        tv.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; sx = lp.x; sy = lp.y }
                MotionEvent.ACTION_MOVE -> { lp.x = sx + (e.rawX - dx).toInt(); lp.y = sy + (e.rawY - dy).toInt(); wm.updateViewLayout(v, lp) }
            }
            true
        }
        wm.addView(tv, lp); views.add(tv)
        val a: Animator? = when (an) {
            1 -> { tv.setLayerType(View.LAYER_TYPE_HARDWARE, null)
                ObjectAnimator.ofPropertyValuesHolder(tv, PropertyValuesHolder.ofFloat("scaleX", 1f, 1.15f),
                    PropertyValuesHolder.ofFloat("scaleY", 1f, 1.15f)).apply { duration = 700 } }
            2 -> { tv.setLayerType(View.LAYER_TYPE_HARDWARE, null)
                ObjectAnimator.ofFloat(tv, "translationY", 0f, -30f).apply { duration = 900 } }
            3 -> {
                val g = LinearGradient(0f, 0f, 600f, 0f, intArrayOf(Color.RED, Color.YELLOW, Color.GREEN,
                    Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED), null, Shader.TileMode.REPEAT)
                tv.paint.shader = g; val m = Matrix()
                ValueAnimator.ofFloat(0f, 600f).apply {
                    duration = 2000; interpolator = android.view.animation.LinearInterpolator()
                    addUpdateListener { m.setTranslate(it.animatedValue as Float, 0f); g.setLocalMatrix(m); tv.invalidate() }
                }
            }
            else -> null
        }
        (a as? ValueAnimator)?.apply { repeatCount = ValueAnimator.INFINITE
            if (an != 3) repeatMode = ValueAnimator.REVERSE; start() }
        tv.tag = a
    }
}
