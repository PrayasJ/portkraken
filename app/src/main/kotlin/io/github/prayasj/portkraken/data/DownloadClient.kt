package io.github.prayasj.portkraken.data

import io.github.prayasj.portkraken.core.download.DownloadTuning
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.util.concurrent.TimeUnit

/**
 * For stores whose games come in many pieces: as many connections as pieces fetched at once, all kept open.
 * Over HTTP/2 they would share a single connection, which one lost packet holds up for all of them.
 */
internal fun downloadClient(): OkHttpClient = OkHttpClient.Builder()
    .protocols(listOf(Protocol.HTTP_1_1))
    .connectionPool(ConnectionPool(DownloadTuning.CHUNKS + 2, 2, TimeUnit.MINUTES))
    .dispatcher(Dispatcher().apply { maxRequests = 64; maxRequestsPerHost = DownloadTuning.CHUNKS + 4 })
    .build()
