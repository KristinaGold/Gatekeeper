package com.example.gatekeeper

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.example.gatekeeper.logic.Config
import com.example.gatekeeper.logic.DecibelMeterDetector
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Foreground-only microphone decibel sampler backed by [AudioRecord].
 * Must be started in onResume() and stopped in onPause() (and before launching voice recognition).
 */
class ForegroundAudioDecibelMonitor(
    private val onDecibel: (db: Float, nowMs: Long) -> Unit,
    private val onUnavailable: () -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)
    private var workerThread: Thread? = null
    private var audioRecord: AudioRecord? = null

    @SuppressLint("MissingPermission")
    fun start() {
        if (running.getAndSet(true)) return

        val sampleRate = Config.DECIBEL_SAMPLE_RATE_HZ
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            running.set(false)
            onUnavailable()
            return
        }

        val bufferSizeBytes = (minBuf * 2).coerceAtLeast(3200)
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSizeBytes
            )
        } catch (_: SecurityException) {
            running.set(false)
            onUnavailable()
            return
        } catch (_: IllegalArgumentException) {
            running.set(false)
            onUnavailable()
            return
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            running.set(false)
            onUnavailable()
            return
        }

        audioRecord = record
        try {
            record.startRecording()
        } catch (_: IllegalStateException) {
            stop()
            onUnavailable()
            return
        }

        val readShorts = ShortArray(1600) // ~100ms chunks at 16kHz
        val thread = Thread({
            while (running.get()) {
                val readCount = try {
                    record.read(readShorts, 0, readShorts.size)
                } catch (_: Exception) {
                    -1
                }
                if (readCount > 0) {
                    val db = DecibelMeterDetector.computeDecibelsFromPcm(readShorts, readCount)
                    val nowMs = SystemClock.elapsedRealtime()
                    mainHandler.post {
                        if (running.get()) {
                            onDecibel(db, nowMs)
                        }
                    }
                } else if (readCount < 0) {
                    break
                }
            }
        }, "GatekeeperDecibelMonitor")
        workerThread = thread
        thread.start()
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        val record = audioRecord
        audioRecord = null
        try {
            record?.stop()
        } catch (_: IllegalStateException) {
            // Already stopped
        }
        try {
            workerThread?.join(250L)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        workerThread = null
        try {
            record?.release()
        } catch (_: Exception) {
            // Ignore release errors
        }
    }
}
