package io.github.prayasj.portkraken.data

import android.os.Build
import io.github.prayasj.portkraken.BuildConfig
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * The one HTTP client for PortKraken's own servers. Every request carries
 * `PortKraken/<version> (Android <api>)`, which the feedback Worker asks for on writes
 * (a fork can copy it: it keeps honest mistakes out, not abuse).
 */
object Http {
    val userAgent = "PortKraken/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.SDK_INT})"

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", userAgent).build())
        }
        .build()
}
