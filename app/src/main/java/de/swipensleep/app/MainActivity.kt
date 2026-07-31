package de.swipensleep.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds

class MainActivity : AppCompatActivity() {

    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Ab Android 13 muss der Nutzer Benachrichtigungen ausdrücklich erlauben
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100
            )
        }

        // AdMob initialisieren und beide Banner laden
        MobileAds.initialize(this) {}
        val adRequest = AdRequest.Builder().build()
        findViewById<AdView>(R.id.adTop).loadAd(adRequest)
        findViewById<AdView>(R.id.adBottom).loadAd(adRequest)

        status = findViewById(R.id.txtStatus)
        val prefs = getSharedPreferences(SleepRemoteService.PREFS, Context.MODE_PRIVATE)

        findViewById<Button>(R.id.btnAccessibility).setOnClickListener {
            showAccessibilityDisclosure()
        }

        findViewById<Button>(R.id.btnLearnSwipe).setOnClickListener {
            learnKey()
        }

        val editTimeout = findViewById<EditText>(R.id.editTimeout)
        editTimeout.setText(prefs.getInt(SleepRemoteService.KEY_TIMEOUT, 60).toString())

        val chkLock = findViewById<CheckBox>(R.id.chkLock)
        chkLock.isChecked = prefs.getBoolean(SleepRemoteService.KEY_ALSO_LOCK, false)
        chkLock.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean(SleepRemoteService.KEY_ALSO_LOCK, checked).apply()
        }

        findViewById<Button>(R.id.btnStartSleep).setOnClickListener {
            val service = SleepRemoteService.instance
            if (service == null) {
                toastServiceMissing()
                return@setOnClickListener
            }
            val sec = editTimeout.text.toString().toIntOrNull() ?: 60
            prefs.edit().putInt(SleepRemoteService.KEY_TIMEOUT, sec).apply()
            if (service.isSleepModeActive()) service.stopSleepMode() else service.startSleepMode()
            updateStatus()
        }

        updateStatus()
    }

    override fun onResume() {
        super.onResume()
        // Nach erteilter Benachrichtigungs-Berechtigung die Anzeige nachholen
        SleepRemoteService.instance?.updateNotification()
        updateStatus()
    }

    private fun learnKey() {
        val service = SleepRemoteService.instance
        if (service == null) {
            toastServiceMissing()
            return
        }
        status.text = getString(R.string.learn_prompt)
        service.learnCallback = { keyCode, deviceId ->
            getSharedPreferences(SleepRemoteService.PREFS, Context.MODE_PRIVATE)
                .edit()
                .putInt(SleepRemoteService.KEY_SWIPE, keyCode)
                .putString(SleepRemoteService.KEY_DEVICE, deviceId)
                .apply()
            runOnUiThread {
                Toast.makeText(this, getString(R.string.learn_saved, keyCode), Toast.LENGTH_LONG).show()
                updateStatus()
            }
        }
    }

    /** Erklärt transparent, wofür die Bedienungshilfen genutzt werden (Google-Play-Vorgabe) */
    private fun showAccessibilityDisclosure() {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.disclosure_title)
            .setMessage(R.string.disclosure_text)
            .setPositiveButton(R.string.disclosure_ok) { _, _ ->
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .setNegativeButton(R.string.disclosure_cancel, null)
            .show()
    }

    private fun toastServiceMissing() {
        Toast.makeText(this, R.string.toast_service_missing, Toast.LENGTH_LONG).show()
    }

    private fun updateStatus() {
        val prefs = getSharedPreferences(SleepRemoteService.PREFS, Context.MODE_PRIVATE)
        val swipe = prefs.getInt(SleepRemoteService.KEY_SWIPE, -1)
        val device = prefs.getString(SleepRemoteService.KEY_DEVICE, "") ?: ""
        val service = SleepRemoteService.instance
        val sb = StringBuilder()
        sb.append(getString(if (service != null) R.string.status_service_on else R.string.status_service_off)).append('\n')
        if (swipe != -1) {
            sb.append(getString(R.string.status_key_set, swipe)).append('\n')
        } else {
            sb.append(getString(R.string.status_key_missing)).append('\n')
        }
        sb.append(getString(if (device.isNotEmpty()) R.string.status_device_ok else R.string.status_device_missing)).append('\n')
        if (service?.isSleepModeActive() == true) sb.append(getString(R.string.status_sleep_active))
        status.text = sb.toString()
    }
}
