package de.swipensleep.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Path
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

class SleepRemoteService : AccessibilityService() {

    companion object {
        // Erlaubt der MainActivity, mit dem laufenden Service zu sprechen
        var instance: SleepRemoteService? = null

        const val PREFS = "sleepremote"
        const val KEY_SWIPE = "swipeKeyCode"
        const val KEY_DEVICE = "remoteDeviceDescriptor"
        const val KEY_TIMEOUT = "timeoutSeconds"
        const val KEY_ALSO_LOCK = "alsoLockScreen"

        /** Ab dieser Druckdauer (ms) gilt ein Tastendruck als "lang" -> Runter-Swipe */
        const val LONG_PRESS_MS = 400L

        // Benachrichtigung
        const val NOTIF_CHANNEL = "swipensleep_status"
        const val NOTIF_ID = 1
        const val ACTION_STOP_SLEEP = "de.swipensleep.app.action.STOP_SLEEP"
        const val ACTION_DISABLE = "de.swipensleep.app.action.DISABLE"
    }

    private val handler = Handler(Looper.getMainLooper())
    private var sleepModeActive = false

    // Wird von der MainActivity gesetzt, wenn die Taste "angelernt" werden soll.
    // Liefert KeyCode + eindeutige Kennung des Eingabegeräts (der Fernbedienung).
    var learnCallback: ((Int, String) -> Unit)? = null

    private val muteRunnable = Runnable { onTimeoutReached() }

    /** Empfängt die Klicks auf die Knöpfe in der Benachrichtigung */
    private val actionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_STOP_SLEEP -> stopSleepMode()
                ACTION_DISABLE -> disableAll()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this

        val filter = IntentFilter().apply {
            addAction(ACTION_STOP_SLEEP)
            addAction(ACTION_DISABLE)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(actionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(actionReceiver, filter)
        }

        createNotificationChannel()
        updateNotification()
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacks(muteRunnable)
        runCatching { unregisterReceiver(actionReceiver) }
        notificationManager().cancel(NOTIF_ID)
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { /* nicht benötigt */ }
    override fun onInterrupt() { /* nicht benötigt */ }

    /** Eindeutige, stabile Kennung des Geräts, von dem der Tastendruck kam */
    private fun deviceIdOf(event: KeyEvent): String {
        return event.device?.descriptor ?: ""
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        // Anlern-Modus: nächste gedrückte Taste an die App melden (geht auch im Pausen-Zustand)
        learnCallback?.let { cb ->
            if (event.action == KeyEvent.ACTION_DOWN) {
                cb(event.keyCode, deviceIdOf(event))
                learnCallback = null
            }
            return true // Taste schlucken
        }

        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val swipeKey = prefs.getInt(KEY_SWIPE, -1)
        val remoteDevice = prefs.getString(KEY_DEVICE, "") ?: ""

        // Nur Tastendrücke abfangen, die von der angelernten Fernbedienung kommen.
        // Die Handytasten (z.B. Lautstärke) funktionieren dadurch ganz normal weiter.
        if (remoteDevice.isNotEmpty() && deviceIdOf(event) != remoteDevice) {
            return super.onKeyEvent(event)
        }

        if (event.keyCode == swipeKey) {
            // Erst beim Loslassen entscheiden, wie lange gedrückt wurde:
            // kurz  -> Hoch-Swipe  (nächstes Video)
            // lang  -> Runter-Swipe (vorheriges Video)
            if (event.action == KeyEvent.ACTION_UP) {
                val pressDuration = event.eventTime - event.downTime
                performSwipe(up = pressDuration < LONG_PRESS_MS)
                resetTimer()
            }
            return true // Original-Tastendruck (z.B. Lautstärke) unterdrücken
        }
        return super.onKeyEvent(event)
    }

    /**
     * Wischgeste in der Bildschirmmitte.
     * up = true:  von unten nach oben  -> nächstes Video
     * up = false: von oben nach unten  -> vorheriges Video
     */
    private fun performSwipe(up: Boolean) {
        val dm = resources.displayMetrics
        val x = dm.widthPixels / 2f
        val yLow = dm.heightPixels * 0.70f
        val yHigh = dm.heightPixels * 0.25f
        val path = Path().apply {
            if (up) {
                moveTo(x, yLow); lineTo(x, yHigh)
            } else {
                moveTo(x, yHigh); lineTo(x, yLow)
            }
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 250))
            .build()
        dispatchGesture(gesture, null, null)
    }

    // ---------- Einschlaf-Modus ----------

    fun startSleepMode() {
        sleepModeActive = true
        resetTimer()
        updateNotification()
        Toast.makeText(this, R.string.toast_sleep_on, Toast.LENGTH_SHORT).show()
    }

    fun stopSleepMode() {
        sleepModeActive = false
        mutedByApp = false
        handler.removeCallbacks(muteRunnable)
        updateNotification()
        Toast.makeText(this, R.string.toast_sleep_off, Toast.LENGTH_SHORT).show()
    }

    /** App komplett beenden: Dienst deaktiviert sich selbst, Prozess wird beendet */
    fun disableAll() {
        sleepModeActive = false
        mutedByApp = false
        handler.removeCallbacks(muteRunnable)
        notificationManager().cancel(NOTIF_ID)
        Toast.makeText(this, R.string.toast_disabled, Toast.LENGTH_SHORT).show()
        // Deaktiviert den Bedienungshilfen-Dienst (wie ein Ausschalten in den Einstellungen)
        disableSelf()
        // Prozess kurz danach vollständig beenden
        handler.postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 500)
    }

    fun isSleepModeActive() = sleepModeActive

    // Merkt sich, ob die App gerade stummgeschaltet hat, und welche Lautstärke vorher galt
    private var mutedByApp = false
    private var previousVolume = -1

    /** Jeder Swipe (egal in welche Richtung) gilt als Lebenszeichen */
    private fun resetTimer() {
        if (!sleepModeActive) return

        // Erster Swipe nach dem Aufwachen: vorherige Lautstärke wiederherstellen
        if (mutedByApp) {
            val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (previousVolume > 0) {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, previousVolume, 0)
            }
            mutedByApp = false
        }

        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val timeoutSec = prefs.getInt(KEY_TIMEOUT, 60)
        handler.removeCallbacks(muteRunnable)
        handler.postDelayed(muteRunnable, timeoutSec * 1000L)
    }

    /** Timer abgelaufen -> es wurde nicht mehr geswiped -> Nutzer schläft */
    private fun onTimeoutReached() {
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        // Aktuelle Lautstärke merken, dann Medienlautstärke auf 0
        previousVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
        mutedByApp = true
        // Laufendes Video zusätzlich pausieren
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))

        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_ALSO_LOCK, false) && Build.VERSION.SDK_INT >= 28) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        }
        // Modus bleibt AKTIV: Der nächste Swipe stellt die Lautstärke wieder her
        // und startet den Timer neu – bis der Modus in der App gestoppt wird.
    }

    // ---------- Benachrichtigung ----------

    private fun notificationManager() =
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            NOTIF_CHANNEL,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW // leise, kein Ton, kein Aufpoppen
        )
        notificationManager().createNotificationChannel(channel)
    }

    /** Zeigt bzw. aktualisiert die dauerhafte Benachrichtigung */
    fun updateNotification() {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

        // Tippen auf die Benachrichtigung öffnet die App
        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            flags
        )
        val stopSleep = PendingIntent.getBroadcast(
            this, 1,
            Intent(ACTION_STOP_SLEEP).setPackage(packageName),
            flags
        )
        val disable = PendingIntent.getBroadcast(
            this, 2,
            Intent(ACTION_DISABLE).setPackage(packageName),
            flags
        )

        val text = getString(
            if (sleepModeActive) R.string.notif_text_sleep else R.string.notif_text_active
        )

        val builder = Notification.Builder(this, NOTIF_CHANNEL)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(text)
            .setContentIntent(openApp)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    null, getString(R.string.notif_action_disable), disable
                ).build()
            )

        if (sleepModeActive) {
            builder.addAction(
                Notification.Action.Builder(
                    null, getString(R.string.notif_action_stop_sleep), stopSleep
                ).build()
            )
        }

        notificationManager().notify(NOTIF_ID, builder.build())
    }
}
