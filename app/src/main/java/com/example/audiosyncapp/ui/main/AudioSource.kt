package com.example.audiosyncapp.ui.main

data class AudioSource(
    val id: String,
    val name: String,
    val url: String,
    val playlistUrl: String,
    val active: Boolean,
    /** Evento permite metricas sesion backend (solo true si servidor indica estado activable). */
    val metricsEligible: Boolean = false
) {
    override fun toString(): String = name
}
