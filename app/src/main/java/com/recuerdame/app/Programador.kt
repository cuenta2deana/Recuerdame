package com.recuerdame.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices

/** Programa los avisos (aunque el móvil esté bloqueado) y la vigilancia de sitios. */
object Programador {
    const val MITAD = 0
    const val FINAL = 1
    const val LLEGADA = 2
    const val ACCION_AVISO = "com.recuerdame.app.AVISO"

    fun programarTarea(ctx: Context, t: Tarea) {
        alarma(ctx, t.id, MITAD, t.mitad, 1)
        alarma(ctx, t.id, FINAL, t.fin, 1)
        vigilarLugar(ctx, t)
    }

    fun alarma(ctx: Context, id: Int, tipo: Int, cuando: Long, intento: Int) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val i = Intent(ctx, AvisoReceiver::class.java).apply {
            action = ACCION_AVISO
            putExtra("id", id)
            putExtra("tipo", tipo)
            putExtra("intento", intento)
        }
        val pi = PendingIntent.getBroadcast(
            ctx, id * 10 + tipo * 3 + intento, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val exacta = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exacta) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cuando, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cuando, pi)
    }

    fun reprogramarTodo(ctx: Context) {
        val ahora = System.currentTimeMillis()
        for (t in Almacen.tareas(ctx)) {
            if (t.estado != "pendiente" || t.fin < ahora - 60_000L) continue
            if (t.mitad > ahora) alarma(ctx, t.id, MITAD, t.mitad, 1)
            alarma(ctx, t.id, FINAL, maxOf(t.fin, ahora + 60_000L), 1)
            vigilarLugar(ctx, t)
        }
    }

    fun ubicacionSiempre(ctx: Context): Boolean {
        val fina = ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val fondo = Build.VERSION.SDK_INT < 29 ||
            ctx.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return fina && fondo
    }

    @SuppressLint("MissingPermission")
    fun vigilarLugar(ctx: Context, t: Tarea) {
        val clave = t.lugar ?: return
        if (!ubicacionSiempre(ctx)) return
        val sitios = Almacen.lugares(ctx, clave)
        if (sitios.isEmpty()) return
        val duracion = t.fin - System.currentTimeMillis() + 30 * 60_000L
        if (duracion <= 0) return
        val vallas = sitios.mapIndexed { i, (lat, lng) ->
            Geofence.Builder()
                .setRequestId("${t.id}|$i")
                .setCircularRegion(lat, lng, 120f)
                .setExpirationDuration(duracion)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
                .build()
        }
        val req = GeofencingRequest.Builder()
            .setInitialTrigger(0)
            .addGeofences(vallas)
            .build()
        try {
            LocationServices.getGeofencingClient(ctx).addGeofences(req, avisoLugar(ctx))
        } catch (_: Exception) {
        }
    }

    fun avisoLugar(ctx: Context): PendingIntent {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        return PendingIntent.getBroadcast(ctx, 999_999, Intent(ctx, LugarReceiver::class.java), flags)
    }
}
