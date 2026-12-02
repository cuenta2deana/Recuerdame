package com.recuerdame.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.speech.RecognizerIntent
import android.view.WindowManager
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Pantalla principal: un solo botón grande para hablar. */
class MainActivity : Activity() {
    private var voz: Voz? = null
    private lateinit var lista: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        voz = Voz(this)

        val caja = Ui.columna(this)
        caja.addView(Ui.texto(this, "Hola Ana", 40f))
        val hablar = Ui.boton(this, "🎙️\n\nPulsa y cuéntame\nqué vas a hacer") { escuchar() }
        hablar.textSize = 30f
        hablar.minHeight = Ui.dp(this, 280)
        caja.addView(hablar)
        lista = Ui.texto(this, "", 22f)
        caja.addView(lista)

        val ajustes = Ui.boton(this, "Preparar el móvil") { prepararMovil() }
        ajustes.textSize = 16f
        caja.addView(ajustes)
        val prueba = Ui.boton(this, "Probar un aviso (1 minuto)") { probar() }
        prueba.textSize = 16f
        caja.addView(prueba)

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(caja)
        })
        pedirPermisos()
    }

    override fun onResume() {
        super.onResume()
        refrescar()
    }

    override fun onDestroy() {
        voz?.cerrar()
        super.onDestroy()
    }

    private fun escuchar() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Hola Ana. ¿Qué vas a hacer?")
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
        }
        try {
            startActivityForResult(i, HABLAR)
        } catch (e: ActivityNotFoundException) {
            lista.text = "Este móvil no tiene activado el dictado por voz de Google."
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != HABLAR || resultCode != RESULT_OK) return
        val frase = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return
        Almacen.anotarDiario(this, frase)
        val tareas = Tareas.crear(this, frase)
        if (tareas.isEmpty()) {
            voz?.decir(Frases.NO_ENTENDIDO)
            return
        }
        tareas.forEach {
            Almacen.guardar(this, it)
            Programador.programarTarea(this, it)
        }
        voz?.decir(Frases.apuntado(tareas))
        refrescar()
    }

    private fun refrescar() {
        val ahora = System.currentTimeMillis()
        val fmt = SimpleDateFormat("HH:mm", Locale("es", "ES"))
        val pend = Almacen.tareas(this).filter { it.estado == "pendiente" && it.fin + 3_600_000L > ahora }
        lista.text = if (pend.isEmpty()) "" else
            "Tienes apuntado:\n\n" + pend.joinToString("\n") { "• ${it.texto} (hacia las ${fmt.format(Date(it.inicio))})" }
    }

    private fun probar() {
        val t = Tarea(Almacen.nuevoId(this), "probar Recuérdame", 2, System.currentTimeMillis(), null)
        Almacen.guardar(this, t)
        Programador.programarTarea(this, t)
        lista.text = "Aviso de prueba en 1 minuto. Puedes bloquear el móvil."
    }

    // ---------- Permisos ----------
    private fun concedido(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun pedirPermisos() {
        val faltan = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33 && !concedido(Manifest.permission.POST_NOTIFICATIONS))
            faltan += Manifest.permission.POST_NOTIFICATIONS
        if (!concedido(Manifest.permission.ACCESS_FINE_LOCATION)) {
            faltan += Manifest.permission.ACCESS_FINE_LOCATION
            faltan += Manifest.permission.ACCESS_COARSE_LOCATION
        }
        if (faltan.isNotEmpty()) requestPermissions(faltan.toTypedArray(), PERMISOS)
        else pedirUbicacionSiempre()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PERMISOS) pedirUbicacionSiempre()
    }

    private fun pedirUbicacionSiempre() {
        if (Build.VERSION.SDK_INT < 29) return
        if (!concedido(Manifest.permission.ACCESS_FINE_LOCATION)) return
        if (concedido(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) return
        AlertDialog.Builder(this)
            .setTitle("Hola Ana")
            .setMessage("Para avisarte cuando llegues a la tienda o a Correos, en la siguiente pantalla elige «Permitir siempre».")
            .setPositiveButton("Vale") { _, _ ->
                requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), PERMISO_FONDO)
            }
            .setNegativeButton("Ahora no", null)
            .show()
    }

    private fun prepararMovil() {
        pedirPermisos()
        val pm = getSystemService(PowerManager::class.java)
        val nm = getSystemService(NotificationManager::class.java)
        try {
            when {
                !pm.isIgnoringBatteryOptimizations(packageName) ->
                    startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent() ->
                    startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
                else -> lista.text = "Todo listo ✔"
            }
        } catch (_: Exception) {
            lista.text = "Revisa en Ajustes > Aplicaciones > Recuérdame: batería sin restricciones."
        }
    }

    companion object {
        private const val HABLAR = 1
        private const val PERMISOS = 2
        private const val PERMISO_FONDO = 3
    }
}

/** Pantalla del aviso: se enciende aunque el móvil esté bloqueado y habla con calma. */
class AvisoActivity : Activity() {
    private var voz: Voz? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        mostrar(intent)
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        setIntent(i)
        mostrar(i)
    }

    private fun mostrar(i: Intent) {
        val texto = i.getStringExtra("texto")
        if (texto == null) {
            finish(); return
        }
        val id = i.getIntExtra("id", -1)
        val tipo = i.getIntExtra("tipo", Programador.MITAD)
        val intento = i.getIntExtra("intento", 1)
        getSystemService(NotificationManager::class.java).cancel(i.getIntExtra("notif", 0))

        val caja = Ui.columna(this)
        caja.addView(Ui.texto(this, texto, 30f))
        if (tipo == Programador.FINAL) {
            caja.addView(Ui.boton(this, "Sí, ya está") { responder(id, true, intento) })
            caja.addView(Ui.boton(this, "Todavía no") { responder(id, false, intento) })
        } else {
            caja.addView(Ui.boton(this, "Vale, gracias") { finish() })
        }
        setContentView(caja)

        voz?.cerrar()
        voz = Voz(this).also { it.decir(texto) }
    }

    private fun responder(id: Int, hecho: Boolean, intento: Int) {
        val frase = when {
            hecho -> {
                Almacen.marcar(this, id, "hecha")
                Almacen.tarea(this, id)?.let { Almacen.confirmarCandidato(this, it) }
                Frases.HECHO
            }
            intento == 1 -> {
                Programador.alarma(this, id, Programador.FINAL, System.currentTimeMillis() + 20 * 60_000L, 2)
                Frases.TODAVIA_1
            }
            else -> {
                Almacen.marcar(this, id, "cerrada")
                Frases.TODAVIA_2
            }
        }
        val caja = Ui.columna(this)
        caja.addView(Ui.texto(this, frase, 30f))
        caja.addView(Ui.boton(this, "Cerrar") { finish() })
        setContentView(caja)
        voz?.decir(frase)
    }

    override fun onDestroy() {
        voz?.cerrar()
        super.onDestroy()
    }
}
