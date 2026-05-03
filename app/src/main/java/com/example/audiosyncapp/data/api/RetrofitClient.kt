package com.example.audiosyncapp.data.api

import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.example.audiosyncapp.data.local.TokenManager
import com.radiosync.BuildConfig
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.net.Inet4Address
import java.net.InetAddress
import java.util.Collections
import java.util.concurrent.TimeUnit

/**
 * Único entrypoint para HTTP. Mantiene un par de [OkHttpClient] como singletons:
 *  - [unauthClient]: sin auth. Lo usa [authService] para refrescar tokens (evita recursión con
 *    [TokenAuthenticator]).
 *  - [authClient]: agrega [AuthHeaderInterceptor] (token dinámico) y [TokenAuthenticator]
 *    (refresh + retry en 401). Es la "single source of truth" para auth y lo consumen tanto
 *    Retrofit (API) como ExoPlayer (HLS) vía [createPlayerHttpDataSourceFactory].
 *
 * El header `Authorization` SOLO se inyecta para hosts en [allowedHosts] (por defecto el de
 * `BASE_URL`), de modo que redirects a CDNs externos no reciben el Bearer.
 */
object RetrofitClient {
    private val BASE_URL = ApiConfig.BASE_URL

    private val allowedHosts: MutableSet<String> = Collections.synchronizedSet(
        mutableSetOf<String>().apply {
            Uri.parse(BASE_URL).host?.let { add(it) }
        }
    )

    @Volatile private var unauthClient: OkHttpClient? = null
    @Volatile private var authClient: OkHttpClient? = null
    @Volatile private var refreshAuthService: AuthApiService? = null

    /**
     * Permite agregar hosts adicionales (ej. dominio propio que sirve HLS) a la whitelist del
     * header `Authorization`. Llamar antes de la primera request si es posible.
     */
    fun allowAuthHost(host: String) {
        allowedHosts.add(host)
    }

    private fun loggingInterceptor(): HttpLoggingInterceptor =
        HttpLoggingInterceptor().apply {
            level = if (ApiConfig.ENABLE_HTTP_LOGS) {
                HttpLoggingInterceptor.Level.BODY
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }

    private fun baseClientBuilder(): OkHttpClient.Builder =
        OkHttpClient.Builder()
            // Prefer IPv4 to avoid UnknownHostException issues in some networks/emulators
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    return Dns.SYSTEM.lookup(hostname).sortedBy { it !is Inet4Address }
                }
            })
            .addInterceptor(loggingInterceptor())
            .connectTimeout(ApiConfig.CONNECT_TIMEOUT, TimeUnit.SECONDS)
            .readTimeout(ApiConfig.READ_TIMEOUT, TimeUnit.SECONDS)
            .writeTimeout(ApiConfig.WRITE_TIMEOUT, TimeUnit.SECONDS)

    private fun getUnauthClient(): OkHttpClient {
        return unauthClient ?: synchronized(this) {
            unauthClient ?: baseClientBuilder().build().also { unauthClient = it }
        }
    }

    /**
     * [AuthApiService] sin authenticator, dedicado al refresh. Reutiliza el connection pool del
     * [unauthClient].
     */
    private fun getRefreshAuthService(): AuthApiService {
        return refreshAuthService ?: synchronized(this) {
            refreshAuthService ?: Retrofit.Builder()
                .baseUrl(BASE_URL)
                .client(getUnauthClient())
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(AuthApiService::class.java)
                .also { refreshAuthService = it }
        }
    }

    private fun getAuthClient(tokenManager: TokenManager): OkHttpClient {
        return authClient ?: synchronized(this) {
            authClient ?: getUnauthClient().newBuilder()
                .addInterceptor(AuthHeaderInterceptor(tokenManager, allowedHosts))
                .authenticator(TokenAuthenticator(tokenManager, getRefreshAuthService()))
                .build()
                .also { authClient = it }
        }
    }

    private fun retrofit(client: OkHttpClient): Retrofit =
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()

    fun createAuthService(): AuthApiService = getRefreshAuthService()

    fun createAuthenticatedService(tokenManager: TokenManager): AuthApiService =
        retrofit(getAuthClient(tokenManager)).create(AuthApiService::class.java)

    fun createSessionService(tokenManager: TokenManager): SessionApiService =
        retrofit(getAuthClient(tokenManager)).create(SessionApiService::class.java)

    /**
     * `DataSource.Factory` para ExoPlayer apoyado en el mismo [authClient]. Esto garantiza que
     * tanto manifests `.m3u8` como segmentos `.ts` reciban el token vigente vía
     * [AuthHeaderInterceptor] y reintenten ante 401 vía [TokenAuthenticator], sin duplicar
     * lógica de refresh.
     */
    fun createPlayerHttpDataSourceFactory(tokenManager: TokenManager): DataSource.Factory =
        OkHttpDataSource.Factory(getAuthClient(tokenManager))
            .setUserAgent("AudioSyncApp/${BuildConfig.VERSION_NAME}")
}
