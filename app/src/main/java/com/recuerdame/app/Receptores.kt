package com.recuerdame.app

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

/** Recibe la hora de cada aviso, y el reinicio del móvil para volver a programarlos. */
class AvisoReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> Programador.reprogramarTodo(ctx)
            Programador.ACCION_AVISO -> {
                val id = intent.getIntExtra("id", -1)
                val tipo = intent.getIntExtra("tipo", Programador.MITAD)
                val intento = intent.getIntExtra("intento", 1)
                val t = Almacen.tarea(ctx, id) ?: return
                if (t.estado != "pendiente") return
                val texto = when {
                    tipo == Programador.MITAD -> Frases.mitad(t)
                    intento == 1 -> Frases.final1(t)
                    else -> Frases.final2(t)
                }
                Notis.mostrar(ctx, t, tipo, intento, texto)
                if (tipo == Programador.MITAD && t.lugar != null) aprenderSitio(ctx, t, goAsync())
            }
        }
    }

    /** A mitad de la tarea, apunta dónde está Ana (se confirma si luego dice "sí, ya está"). */
    @SuppressLint("MissingPermission")
    private fun aprenderSitio(ctx: Context, t: Tarea, pendiente: PendingResult) {
        if (!Programador.ubicacionSiempre(ctx)) {
            pendiente.finish(); return
        }
        try {
            LocationServices.getFusedLocationProviderClient(ctx)
                .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
                .addOnSuccessListener { loc ->
                    if (loc != null) Almacen.guardarCandidato(ctx, t.id, loc.latitude, loc.longitude)
                }
                .addOnCompleteListener { pendiente.finish() }
        } catch (_: Exception) {
            pendiente.finish()
        }
    }
}

/** Avisa cuando Ana llega a un sitio que la app ya conoce. */
class LugarReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val ev = GeofencingEvent.fromIntent(intent) ?: return
        if (ev.hasError() || ev.geofenceTransition != Geofence.GEOFENCE_TRANSITION_ENTER) return
        val ids = ev.triggeringGeofences?.map { it.requestId } ?: return
        val tareas = ids.mapNotNull { it.substringBefore('|').toIntOrNull() }.distinct()
        for (id in tareas) {
            val t = Almacen.tarea(ctx, id) ?: continue
            if (t.estado != "pendiente") continue
            Notis.mostrar(ctx, t, Programador.LLEGADA, 1, Frases.llegada(t))
        }
        try {
            LocationServices.getGeofencingClient(ctx).removeGeofences(ids)
        } catch (_: Exception) {
        }
    }
}
