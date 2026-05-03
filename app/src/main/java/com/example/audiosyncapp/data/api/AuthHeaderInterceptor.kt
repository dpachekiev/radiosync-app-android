package com.example.audiosyncapp.data.api

import com.example.audiosyncapp.data.local.TokenManager
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Inserta `Authorization: Bearer <token>` en cada request, leyendo el token DINÁMICAMENTE desde
 * [TokenManager] en cada `intercept`. Restringe el header a hosts en [allowedHosts] para no
 * filtrar el Bearer a CDNs externos vía redirects.
 *
 * Contrato:
 *  - Está PROHIBIDO cachear el token en este interceptor (campos, lazy, atomics, etc.).
 *  - Está PROHIBIDO precomputar Headers/`setDefaultRequestProperties` con el token.
 *  - Recibe la referencia al [TokenManager], no al string del token, para garantizar frescura.
 *  - Tras un refresh exitoso del [TokenAuthenticator] (que persiste vía `tokenManager.saveTokens`),
 *    el siguiente `intercept` lee el token nuevo automáticamente.
 */
class AuthHeaderInterceptor(
    private val tokenManager: TokenManager,
    private val allowedHosts: Set<String>
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.url.host !in allowedHosts) {
            return chain.proceed(request)
        }
        val token = tokenManager.getAccessToken() ?: return chain.proceed(request)
        val authorized = request.newBuilder()
            .header("Authorization", "Bearer $token")
            .build()
        return chain.proceed(authorized)
    }
}
