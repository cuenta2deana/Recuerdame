package com.recuerdame.app

import android.content.Context
import android.location.Location
import org.json.JSONArray
import org.json.JSONObject

/** Guarda en el móvil las tareas, los sitios aprendidos y el diario. */
object Almacen {
    private fun p(ctx: Context) = ctx.getSharedPreferences("recuerdame", Context.MODE_PRIVATE)

    fun nuevoId(ctx: Context): Int {
        val pr = p(ctx)
        val id = pr.getInt("sigId", 1)
        pr.edit().putInt("sigId", if (id > 200_000) 1 else id + 1).apply()
        return id
    }

    // ---------- Tareas ----------
    private fun leer(ctx: Context) = JSONArray(p(ctx).getString("tareas", "[]"))
    private fun escribir(ctx: Context, a: JSONArray) = p(ctx).edit().putString("tareas", a.toString()).apply()

    fun guardar(ctx: Context, t: Tarea) {
        val a = leer(ctx)
        val limite = System.currentTimeMillis() - 2 * 24 * 3_600_000L
        val nueva = JSONArray()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            if (o.getLong("inicio") > limite) nueva.put(o)
        }
        nueva.put(aJson(t))
        escribir(ctx, nueva)
    }

    fun tareas(ctx: Context): List<Tarea> {
        val a = leer(ctx)
        return (0 until a.length()).map { deJson(a.getJSONObject(it)) }
    }

    fun tarea(ctx: Context, id: Int): Tarea? = tareas(ctx).firstOrNull { it.id == id }

    fun marcar(ctx: Context, id: Int, estado: String) {
        val a = leer(ctx)
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            if (o.getInt("id") == id) o.put("estado", estado)
        }
        escribir(ctx, a)
    }

    private fun aJson(t: Tarea) = JSONObject()
        .put("id", t.id).put("texto", t.texto).put("min", t.minutos)
        .put("inicio", t.inicio).put("lugar", t.lugar ?: "").put("estado", t.estado)

    private fun deJson(o: JSONObject) = Tarea(
        o.getInt("id"), o.getString("texto"), o.getInt("min"), o.getLong("inicio"),
        o.optString("lugar").ifEmpty { null }, o.optString("estado", "pendiente")
    )

    // ---------- Sitios que aprende (súper, Correos...) ----------
    fun lugares(ctx: Context, clave: String): List<Pair<Double, Double>> {
        val o = JSONObject(p(ctx).getString("lugares", "{}"))
        val a = o.optJSONArray(clave) ?: return emptyList()
        return (0 until a.length()).map {
            val x = a.getJSONArray(it)
            x.getDouble(0) to x.getDouble(1)
        }
    }

    fun guardarCandidato(ctx: Context, id: Int, lat: Double, lng: Double) {
        p(ctx).edit().putString("cand_$id", "$lat,$lng").apply()
    }

    /** Cuando Ana dice "sí, ya está", el sitio donde estaba a mitad de tarea se aprende. */
    fun confirmarCandidato(ctx: Context, t: Tarea) {
        val clave = t.lugar ?: return
        val c = p(ctx).getString("cand_${t.id}", null) ?: return
        val partes = c.split(",")
        val lat = partes[0].toDouble()
        val lng = partes[1].toDouble()
        val cerca = lugares(ctx, clave).any { distancia(it.first, it.second, lat, lng) < 150f }
        if (!cerca) {
            val o = JSONObject(p(ctx).getString("lugares", "{}"))
            val a = o.optJSONArray(clave) ?: JSONArray()
            a.put(JSONArray().put(lat).put(lng))
            while (a.length() > 5) a.remove(0)
            o.put(clave, a)
            p(ctx).edit().putString("lugares", o.toString()).apply()
        }
        p(ctx).edit().remove("cand_${t.id}").apply()
    }

    private fun distancia(a: Double, b: Double, c: Double, d: Double): Float {
        val r = FloatArray(1)
        Location.distanceBetween(a, b, c, d, r)
        return r[0]
    }

    // ---------- Diario (todo lo que graba) ----------
    fun anotarDiario(ctx: Context, frase: String) {
        val a = JSONArray(p(ctx).getString("diario", "[]"))
        a.put(JSONObject().put("cuando", System.currentTimeMillis()).put("frase", frase))
        while (a.length() > 300) a.remove(0)
        p(ctx).edit().putString("diario", a.toString()).apply()
    }
}
