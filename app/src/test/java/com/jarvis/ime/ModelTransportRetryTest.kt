package com.jarvis.ime

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class ModelTransportRetryTest {
    @Test fun retriesTransientDnsAndTimeout() {
        var attempts = 0
        var waited = 0L
        val result = withModelTransportRetry({ false }, { waited += it }) {
            when (++attempts) {
                1 -> throw UnknownHostException("temporarily unresolved")
                2 -> throw SocketTimeoutException("temporarily slow")
                else -> "downloaded"
            }
        }
        assertEquals("downloaded", result)
        assertEquals(3, attempts)
        assertEquals(1500L, waited)
    }

    @Test fun fatalFailuresAreNeverRetried() {
        var attempts = 0
        val failure = IOException("invalid response")
        assertSame(failure, assertThrows(IOException::class.java) {
            withModelTransportRetry({ false }, { error("Unexpected retry delay") }) {
                attempts++
                throw failure
            }
        })
        assertEquals(1, attempts)
    }

    @Test fun pauseCancelsAnInProgressRetry() {
        var attempts = 0
        var cancelled = false
        assertThrows(InterruptedException::class.java) {
            withModelTransportRetry({ cancelled }, { cancelled = true }) {
                attempts++
                throw RetryableModelHttpException(503)
            }
        }
        assertEquals(1, attempts)
    }
}
