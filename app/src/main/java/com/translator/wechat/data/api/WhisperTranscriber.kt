package com.translator.wechat.data.api

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

class WhisperTranscriber(
    private val apiEndpoint: String,
    private val apiKey: String,
    private val model: String = "FunAudioLLM/SenseVoiceSmall"
) {

    private var audioRecord: AudioRecord? = null
    private var recordingThread: Thread? = null
    @Volatile
    private var isRecording = false
    private var tempFile: File? = null

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    fun startRecording(cacheDir: File): Boolean {
        if (isRecording) return false

        val sampleRate = 16000
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val audioFormat = AudioFormat.ENCODING_PCM_16BIT
        val bufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)

        if (bufferSize == AudioRecord.ERROR_BAD_VALUE || bufferSize == AudioRecord.ERROR) {
            Log.e(TAG, "Invalid buffer size: $bufferSize")
            return false
        }

        try {
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                channelConfig,
                audioFormat,
                bufferSize * 2
            )
        } catch (e: SecurityException) {
            Log.e(TAG, "No RECORD_AUDIO permission", e)
            return false
        }

        if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
            Log.e(TAG, "AudioRecord failed to initialize")
            audioRecord?.release()
            audioRecord = null
            return false
        }

        tempFile = File(cacheDir, "whisper_recording.wav")
        isRecording = true

        audioRecord?.startRecording()

        recordingThread = Thread {
            writeWavFile(bufferSize, sampleRate)
        }
        recordingThread?.start()

        Log.d(TAG, "Recording started")
        return true
    }

    fun stopRecording(): File? {
        if (!isRecording) return null
        isRecording = false

        try {
            recordingThread?.join(2000)
        } catch (_: InterruptedException) {}

        audioRecord?.stop()
        audioRecord?.release()
        audioRecord = null
        recordingThread = null

        Log.d(TAG, "Recording stopped, file size: ${tempFile?.length()} bytes")
        return tempFile
    }

    suspend fun transcribe(audioFile: File): TranscriptionResult = withContext(Dispatchers.IO) {
        if (!audioFile.exists() || audioFile.length() < 100) {
            return@withContext TranscriptionResult.Error("录音文件无效")
        }

        try {
            val requestBody = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(
                    "file",
                    audioFile.name,
                    audioFile.asRequestBody("audio/wav".toMediaType())
                )
                .addFormDataPart("model", model)
                .build()

            val request = Request.Builder()
                .url(apiEndpoint)
                .header("Authorization", "Bearer $apiKey")
                .post(requestBody)
                .build()

            Log.d(TAG, "Sending audio to $apiEndpoint, size=${audioFile.length()}")

            val response = client.newCall(request).execute()
            val body = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                Log.e(TAG, "Whisper API error ${response.code}: $body")
                return@withContext TranscriptionResult.Error(
                    "语音识别失败 (${response.code}): ${parseErrorMessage(body)}"
                )
            }

            val json = JSONObject(body)
            val text = json.optString("text", "").trim()

            if (text.isEmpty()) {
                TranscriptionResult.Error("未识别到语音内容")
            } else {
                Log.d(TAG, "Transcribed: $text")
                TranscriptionResult.Success(text)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Transcription failed", e)
            TranscriptionResult.Error("语音识别出错: ${e.localizedMessage}")
        }
    }

    fun release() {
        if (isRecording) stopRecording()
        tempFile?.delete()
    }

    private fun writeWavFile(bufferSize: Int, sampleRate: Int) {
        val file = tempFile ?: return
        val buffer = ShortArray(bufferSize)

        try {
            FileOutputStream(file).use { fos ->
                // Write placeholder WAV header (44 bytes)
                fos.write(ByteArray(44))

                var totalBytes = 0L
                while (isRecording) {
                    val read = audioRecord?.read(buffer, 0, buffer.size) ?: -1
                    if (read > 0) {
                        val byteBuffer = ByteArray(read * 2)
                        for (i in 0 until read) {
                            byteBuffer[i * 2] = (buffer[i].toInt() and 0xFF).toByte()
                            byteBuffer[i * 2 + 1] = (buffer[i].toInt() shr 8 and 0xFF).toByte()
                        }
                        fos.write(byteBuffer)
                        totalBytes += byteBuffer.size
                    }
                }

                // Go back and write correct WAV header
                fos.flush()
                writeWavHeader(file, totalBytes, sampleRate)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error writing WAV", e)
        }
    }

    private fun writeWavHeader(file: File, dataSize: Long, sampleRate: Int) {
        val channels = 1
        val bitsPerSample = 16
        val byteRate = sampleRate * channels * bitsPerSample / 8

        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0)
            raf.writeBytes("RIFF")
            raf.writeIntLE((36 + dataSize).toInt())
            raf.writeBytes("WAVE")
            raf.writeBytes("fmt ")
            raf.writeIntLE(16)            // subchunk1 size
            raf.writeShortLE(1)           // PCM format
            raf.writeShortLE(channels)
            raf.writeIntLE(sampleRate)
            raf.writeIntLE(byteRate)
            raf.writeShortLE(channels * bitsPerSample / 8)
            raf.writeShortLE(bitsPerSample)
            raf.writeBytes("data")
            raf.writeIntLE(dataSize.toInt())
        }
    }

    private fun RandomAccessFile.writeIntLE(value: Int) {
        write(value and 0xFF)
        write(value shr 8 and 0xFF)
        write(value shr 16 and 0xFF)
        write(value shr 24 and 0xFF)
    }

    private fun RandomAccessFile.writeShortLE(value: Int) {
        write(value and 0xFF)
        write(value shr 8 and 0xFF)
    }

    private fun parseErrorMessage(body: String): String {
        return try {
            JSONObject(body).optJSONObject("error")?.optString("message") ?: body.take(100)
        } catch (_: Exception) {
            body.take(100)
        }
    }

    companion object {
        private const val TAG = "WhisperTranscriber"

        const val DEFAULT_ENDPOINT = "https://api.siliconflow.cn/v1/audio/transcriptions"
        const val DEFAULT_MODEL = "FunAudioLLM/SenseVoiceSmall"
    }
}

sealed class TranscriptionResult {
    data class Success(val text: String) : TranscriptionResult()
    data class Error(val message: String) : TranscriptionResult()
}
