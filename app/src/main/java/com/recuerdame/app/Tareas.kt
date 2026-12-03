package com.recuerdame.app

import android.content.Context
import java.util.Calendar

data class Tarea(
    val id: Int,
    val texto: String,
    val minutos: Int,
    val inicio: Long,
    val lugar: String?,
    val estado: String = "pendiente"
) {
    val mitad: Long get() = inicio + minutos * 60_000L / 2
    val fin: Long get() = inicio + minutos * 60_000L
}

/** Separa lo que dice Ana en tareas y calcula cuánto lleva cada una. */
object Tareas {
    private val IC = setOf(RegexOption.IGNORE_CASE)

    // Palabras que siempre separan tareas
    private val fuertes = Regex(
        "\\s*(?:[;.]|\\by luego\\b|\\by después\\b|\\by despues\\b|\\bluego\\b|\\bdespués\\b|\\bdespues\\b|" +
            "\\by también\\b|\\by tambien\\b|\\by además\\b|\\by ademas\\b|\\by más tarde\\b|\\bmás tarde\\b|" +
            "\\bmas tarde\\b|\\by por último\\b|\\bpor último\\b)\\s*",
        IC
    )

    // "y" o coma: solo separan si lo siguiente es una acción ("pan y leche" no se separa)
    private val debiles = Regex("\\s*(?:,|\\by\\b)\\s*", IC)

    private val inicioAccion = Regex(
        "^(?:a|al|voy|vamos|me|tengo|quiero|he|hay|iré|ire|paso|compro|llamo|recojo|bajo|subo|saco|llevo|" +
            "comprar|ir|pasar|recoger|llevar|llamar|sacar|pasear|hacer|enviar|mandar|pagar|devolver|buscar|coger|" +
            "tomar|ver|visitar|echar|tirar|regar|limpiar|preparar|cocinar|poner|bajar|subir|acompañar|quedar|" +
            "mirar|dejar|traer|firmar|entregar|cambiar|arreglar|pedir|cobrar|ingresar|renovar|necesito)\\b",
        IC
    )

    private val relleno = Regex("^(?:y|pues|bueno|entonces|ahora|primero|antes|hoy)\\s+", IC)
    private val coletillas = Regex(
        "\\s+(?:esta tarde|esta mañana|esta noche|ahora mismo|ahora|en un rato|dentro de un rato|" +
            "en media hora|dentro de media hora|en una hora|dentro de una hora|dentro de \\d+ minutos|en \\d+ minutos)\\s*$",
        IC
    )
    private val irA = Regex(
        "^(?:voy|vamos|me voy|iré|ire|tengo que ir|quiero ir|he de ir|hay que ir|necesito ir)\\s+(a la|al|a)\\s+(.*)$",
        IC
    )
    private val quiero = Regex("^(?:tengo que|quiero|he de|hay que|me toca|necesito)\\s+", IC)

    fun crear(ctx: Context, frase: String): List<Tarea> {
        val ahora = System.currentTimeMillis()
        var t0 = inicio(frase, ahora)
        return partir(frase).map { texto ->
            val min = minutos(texto)
            val tarea = Tarea(Almacen.nuevoId(ctx), texto, min, t0, lugar(texto))
            t0 += min * 60_000L
            tarea
        }
    }

    fun partir(frase: String): List<String> {
        val res = mutableListOf<String>()
        for (bloque in frase.split(fuertes)) {
            val b = bloque.trim()
            if (b.isNotEmpty()) res.addAll(partirDebil(b))
        }
        return res.map { limpiar(it) }.filter { it.length > 1 }
    }

    private fun partirDebil(b: String): List<String> {
        val trozos = b.split(debiles).map { it.trim() }
        val conectores = debiles.findAll(b).map { it.value.trim() }.toList()
        val res = mutableListOf<String>()
        for ((i, t) in trozos.withIndex()) {
            if (t.isEmpty()) continue
            if (res.isEmpty() || inicioAccion.containsMatchIn(t)) {
                res.add(t)
            } else {
                val c = conectores.getOrNull(i - 1) ?: ","
                val sep = if (c == ",") ", " else " $c "
                res[res.lastIndex] = res.last() + sep + t
            }
        }
        return res
    }

    fun limpiar(t: String): String {
        var s = t.trim().trim('.', ',', ' ')
        repeat(3) { s = s.replace(relleno, "") }
        s = s.replace(coletillas, "")
        val m = irA.find(s)
        if (m != null) {
            val prep = m.groupValues[1]
            val resto = m.groupValues[2]
            val restoEsAccion = inicioAccion.containsMatchIn(resto) &&
                !Regex("^(?:a|al)\\s", IC).containsMatchIn(resto)
            s = if (restoEsAccion) resto else "ir $prep $resto"
        } else {
            s = s.replace(quiero, "")
        }
        if (Regex("^(?:a la|al|a)\\s", IC).containsMatchIn(s)) s = "ir $s"
        // "paso por la panadería" -> "pasar por la panadería"
        val primera = s.substringBefore(' ').lowercase()
        val infinitivo = mapOf(
            "paso" to "pasar", "compro" to "comprar", "llamo" to "llamar", "recojo" to "recoger",
            "bajo" to "bajar", "subo" to "subir", "saco" to "sacar", "llevo" to "llevar"
        )[primera]
        if (infinitivo != null) s = infinitivo + s.substring(primera.length)
        s = s.replace(Regex("^me paso\\b", IC), "pasar")
        return s.trim().replaceFirstChar { it.lowercase() }
    }

    fun minutos(t: String): Int {
        val s = t.lowercase()
        fun h(p: String) = Regex(p).containsMatchIn(s)
        return when {
            esLlamada(s) -> 10
            h("médico|medico|ambulatorio|\\bcap\\b|hospital|dentista|análisis|analisis") -> 60
            h("correos|banco|ayuntamiento|gestor|notar") -> 40
            h("perro|pasear|paseo|caminar") -> 30
            h("compra|súper|super|mercado|mercadona|tienda|carrefour|lidl|bonpreu|caprabo|consum") -> 30
            h("farmacia") -> 20
            h("\\bpan\\b|panader|\\bforn\\b") -> 15
            h("basura|buzón|buzon|llamar") -> 10
            else -> 25
        }
    }

    fun lugar(t: String): String? {
        val s = t.lowercase()
        fun h(p: String) = Regex(p).containsMatchIn(s)
        return when {
            esLlamada(s) -> null // una llamada se hace desde casa: no hay que avisar al llegar a ningún sitio
            h("correos") -> "correos"
            h("farmacia") -> "farmacia"
            h("banco|caixa|bbva") -> "banco"
            h("médico|medico|ambulatorio|\\bcap\\b") -> "medico"
            h("panader|\\bforn\\b") -> "panaderia"
            h("compra|súper|super|mercado|mercadona|tienda|carrefour|lidl|bonpreu|caprabo|consum|\\bpan\\b|leche|fruta") -> "compras"
            else -> null
        }
    }

    /** "llamar al médico", "telefonear al banco"... es una llamada, no una visita. */
    private fun esLlamada(s: String) =
        Regex("^(?:llamar|telefonear|hablar por teléfono|hablar por telefono)\\b|\\bpor teléfono\\b|\\bpor telefono\\b")
            .containsMatchIn(s)

    fun nombreLugar(clave: String): String = when (clave) {
        "correos" -> "Correos"
        "farmacia" -> "la farmacia"
        "banco" -> "el banco"
        "medico" -> "el médico"
        "panaderia" -> "la panadería"
        else -> "la tienda"
    }

    /** Si Ana dice "esta tarde", "en un rato", "en 20 minutos"... empieza más tarde. */
    fun inicio(frase: String, ahora: Long): Long {
        val s = frase.lowercase().trim()
        Regex("(?:dentro de|en) (\\d+) minutos").find(s)?.let {
            return ahora + it.groupValues[1].toLong() * 60_000L
        }
        if ("media hora" in s) return ahora + 30 * 60_000L
        if (Regex("(?:dentro de|en) una hora").containsMatchIn(s)) return ahora + 60 * 60_000L

        fun alas(hora: Int): Long {
            val c = Calendar.getInstance().apply {
                timeInMillis = ahora
                set(Calendar.HOUR_OF_DAY, hora)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return maxOf(c.timeInMillis, ahora)
        }
        if ("esta tarde" in s) return alas(17)
        if ("esta noche" in s) return alas(20)
        if (Regex("^(?:luego|más tarde|mas tarde)").containsMatchIn(s) ||
            "en un rato" in s || "dentro de un rato" in s
        ) return ahora + 60 * 60_000L
        return ahora
    }
}

/** Todas las frases de la app. Cámbialas aquí si quieres otro tono. */
object Frases {
    fun apuntado(ts: List<Tarea>): String {
        val textos = ts.map { it.texto }
        val lista = if (textos.size == 1) textos[0]
        else textos.dropLast(1).joinToString(", ") + ", y luego " + textos.last()
        return "Hola Ana. Te lo he apuntado: $lista. Yo te acompaño."
    }

    fun mitad(t: Tarea): String {
        val que = if (t.texto.startsWith("ir ")) "ibas " + t.texto.removePrefix("ir ") else "ibas a ${t.texto}"
        return "Hola Ana, ¿qué tal vas? Solo para acompañarte: $que."
    }

    fun llegada(t: Tarea): String {
        val sitio = Tareas.nombreLugar(t.lugar ?: "")
        return if (t.texto.startsWith("ir ")) "Hola Ana. Ya estás en $sitio."
        else "Hola Ana. Ya estás en $sitio. Venías a ${t.texto}."
    }

    fun final1(t: Tarea) = "Hola Ana, ¿cómo te ha ido? ¿Has podido ${t.texto}?"
    fun final2(t: Tarea) = "Hola Ana, ¿qué tal? ¿Pudiste ${t.texto}?"

    const val HECHO = "¡Qué bien, Ana! Lo dejo apuntado."
    const val TODAVIA_1 = "Vale, Ana. Te lo pregunto otra vez en un ratito."
    const val TODAVIA_2 = "De acuerdo, Ana. Lo dejamos aquí. Que tengas un buen día."
    const val NO_ENTENDIDO = "Hola Ana. No te he entendido bien. ¿Me lo cuentas otra vez?"
}
