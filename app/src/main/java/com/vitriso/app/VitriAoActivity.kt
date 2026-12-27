package com.vitriso.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker

/** Trang vị trí ảo: chọn điểm trên bản đồ rồi bật giả vị trí GPS (học theo app Giả Vị Trí). */
class VitriAoActivity : AppCompatActivity() {

    companion object {
        const val LAT = "lat"
        const val LNG = "lng"
        private const val PREFS = "vitriao"
        private const val MAC_DINH_LAT = 10.7769
        private const val MAC_DINH_LNG = 106.7009
    }

    private lateinit var map: MapView
    private lateinit var marker: Marker
    private lateinit var input: EditText
    private lateinit var nutBatTat: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().userAgentValue =
            "TroLyGHN/1.0 (+https://github.com/trinhconghau22111999-arch/GHN_full)"

        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val lat = intent.getDoubleExtra(LAT, Double.NaN).takeIf { !it.isNaN() }
            ?: prefs.getString("lat", null)?.toDoubleOrNull() ?: MAC_DINH_LAT
        val lng = intent.getDoubleExtra(LNG, Double.NaN).takeIf { !it.isNaN() }
            ?: prefs.getString("lng", null)?.toDoubleOrNull() ?: MAC_DINH_LNG
        val start = GeoPoint(lat, lng)

        input = EditText(this).apply { hint = "Vĩ độ, kinh độ"; setSingleLine() }
        map = MapView(this).apply {
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(15.0)
            controller.setCenter(start)
        }
        marker = Marker(map).apply { setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM) }
        map.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean { chon(p); return true }
            override fun longPressHelper(p: GeoPoint) = false
        }))
        map.overlays.add(marker)
        chon(start)

        fun nut(text: String, action: () -> Unit) = Button(this).apply {
            this.text = text
            isAllCaps = false
            setOnClickListener { action() }
        }

        val hang = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(4))
        }
        hang.addView(nut("←") { finish() }, LinearLayout.LayoutParams(-2, -2))
        hang.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        hang.addView(nut("Đặt") { tuNhap() }, LinearLayout.LayoutParams(-2, -2))

        nutBatTat = nut("") { batTat() }
        val duoi = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(8))
        }
        duoi.addView(nutBatTat, LinearLayout.LayoutParams(-1, dp(52)))
        duoi.addView(
            nut("Mở Tùy chọn nhà phát triển") { moTuyChonNhaPhatTrien() },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        )

        val goc = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        goc.addView(hang, LinearLayout.LayoutParams(-1, -2))
        goc.addView(map, LinearLayout.LayoutParams(-1, 0, 1f))
        goc.addView(duoi, LinearLayout.LayoutParams(-1, -2))
        setContentView(goc)
        capNhatNut()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun chon(p: GeoPoint) {
        marker.position = p
        input.setText("${p.latitude}, ${p.longitude}")
        map.invalidate()
    }

    private fun doiNhap(): GeoPoint? {
        val v = input.text.toString().split(",").mapNotNull { it.trim().toDoubleOrNull() }
        if (v.size != 2 || v[0] !in -90.0..90.0 || v[1] !in -180.0..180.0) {
            toast("Tọa độ không hợp lệ")
            return null
        }
        return GeoPoint(v[0], v[1])
    }

    private fun tuNhap() {
        val p = doiNhap() ?: return
        chon(p)
        map.controller.animateTo(p)
    }

    private fun batTat() {
        if (VitriAoService.active) {
            stopService(Intent(this, VitriAoService::class.java))
            nutBatTat.postDelayed({ capNhatNut() }, 300)
        } else {
            batDau()
        }
    }

    private fun batDau() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            val quyen = mutableListOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.POST_NOTIFICATIONS
            )
            requestPermissions(quyen.toTypedArray(), 1)
            toast("Cấp quyền xong hãy bấm lại")
            return
        }
        val p = doiNhap() ?: return
        chon(p)
        map.controller.animateTo(p)
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString("lat", p.latitude.toString())
            .putString("lng", p.longitude.toString())
            .apply()
        val i = Intent(this, VitriAoService::class.java)
            .putExtra("lat", p.latitude)
            .putExtra("lng", p.longitude)
        startForegroundService(i)
        nutBatTat.postDelayed({ capNhatNut() }, 300)
    }

    private fun capNhatNut() {
        val bat = VitriAoService.active
        nutBatTat.text = if (bat) "ON: đang giả vị trí (bấm để tắt)" else "OFF: bấm để bật"
        nutBatTat.setBackgroundColor(if (bat) 0xFF2E7D32.toInt() else 0xFF757575.toInt())
        nutBatTat.setTextColor(0xFFFFFFFF.toInt())
    }

    private fun moTuyChonNhaPhatTrien() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        } catch (e: Exception) {
            toast("Hãy bật Tùy chọn nhà phát triển trước")
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    override fun onResume() {
        super.onResume()
        map.onResume()
        capNhatNut()
    }

    override fun onPause() {
        super.onPause()
        map.onPause()
    }
}
