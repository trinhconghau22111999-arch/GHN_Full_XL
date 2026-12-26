package com.example.goidien

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.format.DateUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File

/** Ghi chú bằng giọng nói cho từng số (vd: đọc lại địa chỉ nhà); mỗi số chỉ giữ bản cuối. */
var Context.batGhiChu: Boolean
    get() = getSharedPreferences("xuong_app", Context.MODE_PRIVATE).getBoolean("bat_ghi_chu", true)
    set(v) = getSharedPreferences("xuong_app", Context.MODE_PRIVATE).edit().putBoolean("bat_ghi_chu", v).apply()

fun khoaGhiChu(so: String): String {
    val s = so.filter { it.isDigit() || it == '+' }
    return if (s.startsWith("+84")) "0" + s.substring(3) else s
}

private fun Context.tepGhiChu(so: String) = File(File(filesDir, "ghi_chu"), "${khoaGhiChu(so)}.m4a")

fun Context.coGhiChu(so: String) = khoaGhiChu(so).isNotEmpty() && tepGhiChu(so).exists()

fun Context.moGhiChu(so: String) {
    if (khoaGhiChu(so).isEmpty()) return
    startActivity(Intent(this, GhiChuActivity::class.java).putExtra("so", so))
}

/** Khung đỏ bo bốn góc quanh nút cây bút, để thấy rõ vùng bấm. */
fun Context.khungNut() = android.graphics.drawable.GradientDrawable().apply {
    setColor(Color.TRANSPARENT)
    setStroke(dp(2), Color.rgb(255, 45, 45))
    cornerRadius = dp(12).toFloat()
}

/** Khung nhỏ: đang ghi thì có nút Lưu; đã có bản ghi thì chạm để nghe, giữ 1 giây để ghi mới. */
class GhiChuActivity : Activity() {
    private lateinit var so: String
    private lateinit var khung: TextView
    private lateinit var nutLuu: Button
    private lateinit var nutXoa: TextView
    private var may: MediaRecorder? = null
    private var phat: MediaPlayer? = null
    private var batDau = 0L
    private val tay = Handler(Looper.getMainLooper())
    private val tam by lazy { File(cacheDir, "ghi_chu_tam.m4a") }

    private val dongHo = object : Runnable {
        override fun run() {
            if (may == null) return
            val giay = (SystemClock.elapsedRealtime() - batDau) / 1000
            khung.text = "● Đang ghi  ${DateUtils.formatElapsedTime(giay)}"
            tay.postDelayed(this, 500)
        }
    }
    private val giuLau = Runnable {
        daGiu = true
        khung.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        xinGhi()
    }
    private var daGiu = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        so = intent.getStringExtra("so").orEmpty()
        if (khoaGhiChu(so).isEmpty()) {
            finish()
            return
        }
        khung = chu("", 18f).apply {
            gravity = Gravity.CENTER
            setTextColor(CHU)
            background = khungNeon(NEON, Color.TRANSPARENT, 14)
            minHeight = dp(96)
        }
        nutLuu = nut("Lưu", NEON) { luu() }
        val goc = cot().apply {
            setPadding(dp(16), dp(12), dp(16), dp(16))
            // Trái: chữ "Xoá" (có hỏi lại). Phải: × đóng khung
            nutXoa = chu("Xoá", 17f).apply {
                setTextColor(DO)
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, 0)
                contentDescription = "Xoá bản ghi"
                setOnClickListener { hoiXoa() }
            }
            val nutDong = chu("✕", 22f).apply {
                setTextColor(CHU)
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, 0)
                contentDescription = "Đóng"
                setOnClickListener {
                    dungGhi() // đang ghi mà đóng thì bỏ bản đang ghi, bản cũ còn nguyên
                    finish()
                }
            }
            addView(android.widget.FrameLayout(this@GhiChuActivity).apply {
                addView(chu("Ghi chú • $so", 16f).apply { setTextColor(NEON) },
                    android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply {
                        leftMargin = dp(48)
                        rightMargin = dp(48)
                    })
                addView(nutXoa, android.widget.FrameLayout.LayoutParams(dp(48), dp(40), Gravity.START or Gravity.CENTER_VERTICAL))
                addView(nutDong, android.widget.FrameLayout.LayoutParams(dp(48), dp(40), Gravity.END or Gravity.CENTER_VERTICAL))
            }, -1, -2)
            addView(khung, -1, -2)
            addView(nutLuu, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        }
        setContentView(goc)
        window.setBackgroundDrawable(khungNeon(NEON, NEN_PHIM, 18))
        window.setLayout(dp(300), WindowManager.LayoutParams.WRAP_CONTENT)

        khung.setOnTouchListener { _, e ->
            if (may == null && coGhiChu(so)) {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        daGiu = false
                        tay.postDelayed(giuLau, 1000)
                    }
                    MotionEvent.ACTION_UP -> {
                        tay.removeCallbacks(giuLau)
                        if (!daGiu) ngheHoacDung()
                    }
                    MotionEvent.ACTION_CANCEL -> tay.removeCallbacks(giuLau)
                }
            }
            true
        }

        if (coGhiChu(so)) cheDoNghe() else xinGhi()
    }

    private fun cheDoNghe() {
        nutLuu.visibility = View.GONE
        nutXoa.visibility = View.VISIBLE
        setFinishOnTouchOutside(true)
        khung.text = "▶ Chạm để nghe\nGiữ 1 giây để ghi bản mới"
    }

    private fun hoiXoa() {
        tay.removeCallbacks(giuLau)
        dungNghe()
        cheDoNghe()
        android.app.AlertDialog.Builder(this)
            .setTitle("Xoá bản ghi?")
            .setMessage("Bản ghi chú của $so sẽ bị xoá, không lấy lại được.")
            .setPositiveButton("Xoá") { _, _ ->
                bao(if (tepGhiChu(so).delete()) "Đã xoá bản ghi" else "Không xoá được bản ghi")
                finish()
            }
            .setNegativeButton("Không", null)
            .show()
    }

    private fun xinGhi() {
        dungNghe()
        nutXoa.visibility = View.INVISIBLE // đang ghi thì không xoá
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            khung.text = "Cần quyền Micrô để ghi âm"
            nutLuu.visibility = View.GONE
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        } else {
            ghi()
        }
    }

    override fun onRequestPermissionsResult(ma: Int, quyen: Array<out String>, kq: IntArray) {
        super.onRequestPermissionsResult(ma, quyen, kq)
        if (kq.firstOrNull() == PackageManager.PERMISSION_GRANTED) ghi()
        else {
            bao("Chưa có quyền Micrô nên không ghi được")
            finish()
        }
    }

    private fun ghi() {
        if (may != null) return
        tam.delete()
        @Suppress("DEPRECATION")
        val m = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
        try {
            m.setAudioSource(MediaRecorder.AudioSource.MIC)
            m.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            m.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            m.setAudioSamplingRate(44100)
            m.setAudioEncodingBitRate(96000)
            m.setOutputFile(tam.path)
            m.prepare()
            m.start()
        } catch (_: Exception) {
            m.release()
            bao("Không ghi âm được (micrô đang bận?)")
            finish()
            return
        }
        may = m
        batDau = SystemClock.elapsedRealtime()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setFinishOnTouchOutside(false) // lỡ chạm ra ngoài không mất bản đang ghi
        nutLuu.visibility = View.VISIBLE
        dongHo.run()
    }

    /** Dừng máy ghi; trả về true nếu tệp tạm dùng được. */
    private fun dungGhi(): Boolean {
        val m = may ?: return false
        may = null
        tay.removeCallbacks(dongHo)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        return try {
            m.stop()
            tam.length() > 0
        } catch (_: Exception) {
            false
        } finally {
            m.release()
        }
    }

    private fun luu() {
        if (!dungGhi()) {
            bao("Bản ghi quá ngắn, chưa lưu")
            finish()
            return
        }
        val dich = tepGhiChu(so)
        dich.parentFile?.mkdirs()
        // Đổi tên đè lên: bản cũ chỉ mất khi bản mới đã ghi xong
        bao(if (tam.renameTo(dich)) "Đã lưu ghi chú" else "Không lưu được ghi chú")
        finish()
    }

    private fun ngheHoacDung() {
        if (phat != null) {
            dungNghe()
            cheDoNghe()
            return
        }
        val p = MediaPlayer()
        try {
            p.setDataSource(tepGhiChu(so).path)
            p.prepare()
            p.setOnCompletionListener { dungNghe(); cheDoNghe() }
            p.start()
        } catch (_: Exception) {
            p.release()
            bao("Không mở được bản ghi")
            return
        }
        phat = p
        khung.text = "■ Đang phát (${DateUtils.formatElapsedTime(p.duration / 1000L)})\nChạm để dừng"
    }

    private fun dungNghe() {
        phat?.release()
        phat = null
    }

    override fun onStop() {
        super.onStop()
        tay.removeCallbacks(giuLau)
        dungNghe()
        // Rời khung khi đang ghi: số chưa có bản nào thì lưu luôn, có rồi thì giữ bản cũ
        if (may != null) {
            if (!coGhiChu(so)) luu() else {
                dungGhi()
                bao("Chưa bấm Lưu nên vẫn giữ bản ghi cũ")
                finish()
            }
        }
    }

    override fun onDestroy() {
        dungGhi()
        dungNghe()
        super.onDestroy()
    }

    private fun bao(s: String) = Toast.makeText(applicationContext, s, Toast.LENGTH_SHORT).show()
}
