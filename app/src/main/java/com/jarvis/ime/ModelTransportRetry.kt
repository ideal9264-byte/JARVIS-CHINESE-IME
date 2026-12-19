package com.jarvis.ime

import java.io.EOFException
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

internal class RetryableModelHttpException(status: Int) : IOException("下载服务器暂不可用（HTTP $status）")

/** Retry only transient transport failures; callers must start a fresh output for each attempt. */
internal fun <T> withModelTransportRetry(
    cancelled: () -> Boolean,
    wait: (Long) -> Unit = { Thread.sleep(it) },
    fetch: () -> T
): T {
    fun stopIfCancelled() {
        if (cancelled() || Thread.currentThread().isInterrupted) throw InterruptedException("已暂停")
    }
    for (attempt in 0..2) {
        stopIfCancelled()
        try {
            return fetch()
        } catch (error: IOException) {
            val transient = error is UnknownHostException || error is SocketException ||
                error is SocketTimeoutException || error is EOFException || error is RetryableModelHttpException
            if (!transient || attempt == 2) throw error
            // Small slices let the download's pause control interrupt the backoff.
            repeat(5 shl attempt) {
                stopIfCancelled()
                wait(100L)
            }
        }
    }
    error("unreachable")
}
