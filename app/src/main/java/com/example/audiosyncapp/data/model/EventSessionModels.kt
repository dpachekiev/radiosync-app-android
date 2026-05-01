package com.example.audiosyncapp.data.model

import com.google.gson.annotations.SerializedName

/** Resumen opcional devuelto por backend en cada stream. */
data class StreamEventPayload(
    @SerializedName("estado") val estado: String? = null
)
