package com.recuerdame.app

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.MediaPlayer
import android.os.Build
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

/**
 * Habla con voz lenta y tranquila.
 * Si existe el archivo app/src/main/res/raw/hola_ana.mp3 (grabado por alguien de confianza),
 * suena primero esa grabación y la voz del móvil dice el resto del mensaje.
 */
class Voz(private val ctx: Context) : TextToSpeech.OnInitListener {
    private val tts = TextToSpeech(ctx.applicationContext, this)
    private var listo = false
    private var pendiente: String? = null
    private var player: MediaPlayer? = null

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale("es", "ES")
            tts.setSpeechRate(0.8f)
            listo = true
            pendiente?.let { hablarAhora(it) }
            pendiente = null
        }
    }

    fun decir(texto: String) {
        val saludo = idSaludo(ctx)
        if (saludo != 0 && texto.startsWith("Hola Ana")) {
            val resto = texto.removePrefix("Hola Ana").trimStart(',', '.', ' ')
            player?.release()
            val mp = MediaPlayer.create(ctx, saludo)
            if (mp == null) {
                hablar(texto); return
            }
            player = mp
            mp.setOnCompletionListener {
                it.release()
                player = null
                hablar(resto)
            }
            mp.start()
        } else {
            hablar(texto)
        }
    }

    private fun hablar(t: String) {
        if (listo) hablarAhora(t) else pendiente = t
    }

    private fun hablarAhora(t: String) {
        tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "recuerdame")
    }

    fun cerrar() {
        player?.release()
        player = null
        tts.stop()
        tts.shutdown()
    }

    companion object {
        fun idSaludo(ctx: Context): Int =
            ctx.resources.getIdentifier("hola_ana", "raw", ctx.packageName)
    }
}

/** Notificaciones que se ven y suenan aunque el móvil esté bloqueado. */
object Notis {
    private const val CANAL = "avisos"

    private fun canal(ctx: Context): String {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CANAL) == null) {
            val c = NotificationChannel(CANAL, "Avisos de Recuérdame", NotificationManager.IMPORTANCE_HIGH)
            c.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            nm.createNotificationChannel(c)
        }
        return CANAL
    }

    fun mostrar(ctx: Context, t: Tarea, tipo: Int, intento: Int, texto: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        val notifId = t.id * 10 + tipo * 3 + intento
        val abrir = Intent(ctx, AvisoActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("id", t.id)
            putExtra("tipo", tipo)
            putExtra("intento", intento)
            putExtra("texto", texto)
            putExtra("notif", notifId)
        }
        val pi = PendingIntent.getActivity(
            ctx, notifId, abrir,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(ctx, canal(ctx))
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Recuérdame")
            .setContentText(texto)
            .setStyle(Notification.BigTextStyle().bigText(texto))
            .setContentIntent(pi)
            .setFullScreenIntent(pi, true)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(notifId, n)
    }
}

/** Piezas sencillas de pantalla: letra grande y colores cálidos. */
object Ui {
    fun dp(a: Activity, v: Int) = (v * a.resources.displayMetrics.density).toInt()

    fun columna(a: Activity) = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        val p = dp(a, 24)
        setPadding(p, p, p, p)
        setBackgroundColor(Color.parseColor("#FFF8EE"))
    }

    fun texto(a: Activity, s: String, tam: Float) = TextView(a).apply {
        text = s
        textSize = tam
        setTextColor(Color.parseColor("#3A2E25"))
        gravity = Gravity.CENTER
        setPadding(0, dp(a, 12), 0, dp(a, 12))
    }

    fun boton(a: Activity, s: String, alPulsar: () -> Unit) = Button(a).apply {
        text = s
        textSize = 24f
        isAllCaps = false
        setTextColor(Color.parseColor("#3A2E25"))
        setBackgroundColor(Color.parseColor("#F5D3A8"))
        setOnClickListener { alPulsar() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(a, 16) }
        val p = dp(a, 16)
        setPadding(p, p, p, p)
    }
}
