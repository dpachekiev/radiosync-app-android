package com.example.audiosyncapp.data.model

/**
 * Estado de emisión tal como lo puede informar el backend en listados de streams.
 */
enum class BroadcastEventEstado(val wireNames: Set<String>) {
    POR_COMENZAR(setOf("POR_COMENZAR", "por_comenzar", "PorComenzar")),
    EN_VIVO(setOf("EN_VIVO", "en_vivo", "ENVIVO", "EnVivo")),
    OTHER(emptySet());

    companion object {
        fun fromRaw(raw: String?): BroadcastEventEstado {
            val s = raw?.trim() ?: return OTHER
            return BroadcastEventEstado.entries.firstOrNull { est ->
                est.wireNames.any { it.equals(s, ignoreCase = true) } ||
                    est.name.equals(s, ignoreCase = true)
            } ?: OTHER
        }
    }
}

/** Solo [POR_COMENZAR] y [EN_VIVO]: enviar start / heartbeat / switch. */
fun shouldTrack(estado: BroadcastEventEstado): Boolean =
    estado == BroadcastEventEstado.POR_COMENZAR || estado == BroadcastEventEstado.EN_VIVO
