package com.example.musifly.offline

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.example.musifly.AppErrors
import com.example.musifly.AppExceptionMonitor
import com.example.musifly.data.OfflineTrackDao
import com.example.musifly.data.OfflineTrackEntity
import com.example.musifly.streaming.ExtractorDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

class EncryptedOfflineAudio(
    private val context: Context,
    private val dao: OfflineTrackDao
) {
    private val directory = File(context.filesDir, "offline_audio").apply { mkdirs() }

    suspend fun download(trackId: String, title: String, artist: String, url: String, durationMs: Long): OfflineTrackEntity = withContext(Dispatchers.IO) {
        require(url.startsWith("https://")) { "Only HTTPS audio sources can be downloaded." }
        val fileName = fileNameFor(trackId)
        val target = File(directory, "$fileName.mfl")
        val temporary = File(directory, "$fileName.mfl.tmp")
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", ExtractorDownloader.USER_AGENT)
            instanceFollowRedirects = true
        }
        try {
            connection.connect()
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) {
                val message = when (responseCode) {
                    429 -> AppErrors.MSG_RATE_LIMITED
                    401 -> AppErrors.MSG_UNAUTHORIZED
                    else -> "Audio download failed (HTTP $responseCode)."
                }
                throw AppErrors.HttpStatusException(responseCode, message)
            }
            val length = connection.contentLengthLong
            require(length > 0) { "The source did not report a usable audio length." }
            connection.inputStream.use { input -> encrypt(input, length, temporary) }
            if (target.exists()) target.delete()
            check(temporary.renameTo(target)) { "Could not finalize the offline audio file." }
            val entity = OfflineTrackEntity(fileName, trackId, title, artist, url, durationMs, target.length())
            dao.upsert(entity)
            entity
        } catch (failure: Throwable) {
            temporary.delete()
            if (failure is AppErrors.HttpStatusException) throw failure
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            AppExceptionMonitor.record(failure, "Offline download")
            val message = AppErrors.friendlyMessage(failure, "Offline download failed. Check your connection and try again.")
            throw IllegalStateException(message, failure)
        } finally {
            connection.disconnect()
        }
    }

    suspend fun delete(track: OfflineTrackEntity) = withContext(Dispatchers.IO) {
        File(directory, "${track.fileName}.mfl").delete()
        dao.delete(track.fileName)
    }

    fun encryptedFile(track: OfflineTrackEntity) = File(directory, "${track.fileName}.mfl")

    fun mediaItem(track: OfflineTrackEntity): MediaItem = MediaItem.Builder()
        .setMediaId(track.trackId)
        .setUri(offlineUri(track.fileName))
        .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).build())
        .build()

    private fun encrypt(input: java.io.InputStream, length: Long, target: File) {
        DataOutputStream(target.outputStream().buffered()).use { output ->
            output.write(MAGIC)
            output.writeInt(CHUNK_SIZE)
            output.writeLong(length)
            val key = key()
            val buffer = ByteArray(CHUNK_SIZE)
            var chunkIndex = 0L
            var totalRead = 0L
            while (totalRead < length) {
                var count = 0
                while (count < buffer.size && totalRead + count < length) {
                    val read = input.read(buffer, count, minOf(buffer.size - count, (length - totalRead - count).toInt()))
                    if (read < 0) break
                    count += read
                }
                if (count == 0) break
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, key)
                cipher.updateAAD(ByteBuffer.allocate(8).putLong(chunkIndex).array())
                output.write(cipher.iv)
                output.write(cipher.doFinal(buffer, 0, count))
                totalRead += count
                chunkIndex++
            }
            check(totalRead == length) { "Audio source ended before the advertised content length." }
        }
    }

    companion object {
        const val SCHEME = "musifly-offline"
        private const val KEY_ALIAS = "musifly_offline_audio_aes_gcm_v1"
        internal const val CHUNK_SIZE = 64 * 1024
        internal const val IV_SIZE = 12
        internal const val TAG_SIZE = 16
        internal const val HEADER_SIZE = 8 + 4 + 8
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private val MAGIC = "MFLYENC1".toByteArray(Charsets.US_ASCII)

        fun offlineUri(fileName: String): Uri = Uri.Builder().scheme(SCHEME).authority(fileName).build()
        fun fileNameFor(trackId: String): String = MessageDigest.getInstance("SHA-256")
            .digest(trackId.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

        private fun key(): java.security.Key {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            keyStore.getKey(KEY_ALIAS, null)?.let { return it }
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            generator.init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            return generator.generateKey()
        }

        internal fun getKey(): java.security.Key = key()

        internal fun decryptChunk(file: RandomAccessFile, chunkIndex: Long, chunkLength: Int): ByteArray {
            val chunkRecordSize = CHUNK_SIZE + IV_SIZE + TAG_SIZE
            val encryptedOffset = HEADER_SIZE.toLong() + chunkIndex * chunkRecordSize
            file.seek(encryptedOffset)
            val iv = ByteArray(IV_SIZE).also(file::readFully)
            val ciphertext = ByteArray(chunkLength + TAG_SIZE).also(file::readFully)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getKey(), GCMParameterSpec(128, iv))
            cipher.updateAAD(ByteBuffer.allocate(8).putLong(chunkIndex).array())
            return cipher.doFinal(ciphertext)
        }
    }
}

@UnstableApi
class EncryptedOfflineDataSource(private val context: Context) : DataSource {
    private var file: RandomAccessFile? = null
    private var uri: Uri? = null
    private var totalLength = 0L
    private var bytesRemaining = 0L
    private var position = 0L
    private var activeChunkIndex = -1L
    private var activeChunk = ByteArray(0)

    override fun addTransferListener(transferListener: TransferListener) = Unit

    override fun open(dataSpec: DataSpec): Long {
        close()
        val name = dataSpec.uri.host ?: dataSpec.uri.lastPathSegment ?: error("Invalid offline track URI")
        uri = dataSpec.uri
        val opened = RandomAccessFile(File(File(context.filesDir, "offline_audio"), "$name.mfl"), "r")
        file = opened
        try {
            val magic = ByteArray(8).also(opened::readFully)
            require(magic.contentEquals("MFLYENC1".toByteArray(Charsets.US_ASCII))) { "Invalid offline audio file." }
            val chunkSize = opened.readInt()
            require(chunkSize == EncryptedOfflineAudio.CHUNK_SIZE) { "Unsupported offline audio format." }
            totalLength = opened.readLong()
            require(dataSpec.position <= totalLength) { "Seek position exceeds the offline track length." }
            position = dataSpec.position
            bytesRemaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) totalLength - position
                else minOf(dataSpec.length, totalLength - position)
            return bytesRemaining
        } catch (failure: Throwable) {
            // Do not leak the RandomAccessFile when the header is corrupt or the file is missing data.
            runCatching { close() }
            throw failure
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val chunkIndex = position / EncryptedOfflineAudio.CHUNK_SIZE
        if (chunkIndex != activeChunkIndex) {
            val chunkStart = chunkIndex * EncryptedOfflineAudio.CHUNK_SIZE
            val plainLength = minOf(EncryptedOfflineAudio.CHUNK_SIZE.toLong(), totalLength - chunkStart).toInt()
            activeChunk = EncryptedOfflineAudio.decryptChunk(file!!, chunkIndex, plainLength)
            activeChunkIndex = chunkIndex
        }
        val chunkOffset = (position % EncryptedOfflineAudio.CHUNK_SIZE).toInt()
        val count = minOf(length, activeChunk.size - chunkOffset, bytesRemaining.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        activeChunk.copyInto(buffer, offset, chunkOffset, chunkOffset + count)
        position += count
        bytesRemaining -= count
        return count
    }

    override fun getUri(): Uri? = uri
    override fun getResponseHeaders(): Map<String, List<String>> = emptyMap()
    override fun close() {
        runCatching { file?.close() }
        file = null
        activeChunk = ByteArray(0)
        activeChunkIndex = -1
        uri = null
    }
}

@UnstableApi
class OfflineAwareDataSourceFactory(
    private val context: Context,
    private val fallback: DataSource.Factory
) : DataSource.Factory {
    override fun createDataSource(): DataSource = object : DataSource {
        private val listeners = mutableListOf<TransferListener>()
        private var active: DataSource? = null
        override fun addTransferListener(transferListener: TransferListener) {
            listeners += transferListener
            active?.addTransferListener(transferListener)
        }
        override fun open(dataSpec: DataSpec): Long {
            val localCache = dataSpec.uri.scheme == "content" &&
                dataSpec.key?.startsWith(OfflineCacheManager.KEY_PREFIX) == true
            if (localCache) {
                val cached = try {
                    OfflineCacheManager.getOrNull(context)?.localDataSource()?.createDataSource()
                } catch (_: Exception) { null }
                if (cached != null) {
                    try {
                        listeners.forEach(cached::addTransferListener)
                        val length = cached.open(dataSpec)
                        active = cached
                        return length
                    } catch (error: Exception) {
                        runCatching { cached.close() }
                        AppExceptionMonitor.record(error, "Offline cache read; using original source")
                    }
                }
            }
            val created = if (dataSpec.uri.scheme == EncryptedOfflineAudio.SCHEME)
                EncryptedOfflineDataSource(context) else fallback.createDataSource()
            active = created
            return try {
                listeners.forEach(created::addTransferListener)
                created.open(dataSpec)
            } catch (failure: Throwable) {
                runCatching { created.close() }
                active = null
                throw failure
            }
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = active?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
        override fun getUri(): Uri? = active?.uri
        override fun getResponseHeaders(): Map<String, List<String>> = active?.responseHeaders.orEmpty()
        override fun close() {
            runCatching { active?.close() }
            active = null
        }
    }
}
