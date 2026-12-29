package com.example.musifly.streaming

import com.example.musifly.AppErrors
import com.example.musifly.AppExceptionMonitor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import java.io.IOException
import java.util.Locale

/** OkHttp bridge required by NewPipeExtractor. */
internal data class ActiveStreamCallTag(val name: String = "ACTIVE_STREAM")

class ExtractorDownloader(
    private val client: OkHttpClient = StreamResolverRepository.streamClient
) : Downloader() {

    override fun execute(request: Request): Response {
        val url = request.url()
        return try {
            executeChecked(request)
        } catch (error: AppErrors.HttpStatusException) {
            throw error
        } catch (error: IOException) {
            // Offline/timeout/DNS failures: rethrow so callers can classify them via AppErrors.
            AppExceptionMonitor.record(error, "NewPipe extractor network")
            throw error
        } catch (error: Exception) {
            AppExceptionMonitor.record(error, "NewPipe extractor request")
            throw IOException(AppErrors.friendlyMessage(error, "Could not reach the music source."), error)
        }
    }

    private fun executeChecked(request: Request): Response {
        val method = request.httpMethod().uppercase(Locale.ROOT)
        val headers = request.headers().orEmpty()
        val builder = okhttp3.Request.Builder()
            .url(request.url())
            .tag(ActiveStreamCallTag::class.java, ActiveStreamCallTag())
        if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            builder.header("User-Agent", USER_AGENT)
        }
        headers.forEach { (name, values) -> values.forEach { value -> builder.addHeader(name, value) } }

        val contentType = headers.entries
            .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
            ?.value?.firstOrNull()?.toMediaTypeOrNull()
        val payload = request.dataToSend()
        val body = payload?.toRequestBody(contentType)
        val requestBody = when (method) {
            "GET", "HEAD" -> null
            "POST", "PUT", "PATCH" -> body ?: ByteArray(0).toRequestBody(contentType)
            else -> body
        }

        client.newCall(builder.method(method, requestBody).build()).execute().use { response ->
            // Surface quota/auth failures with a typed status so the UI can show a dedicated banner.
            if (response.code == 429 || response.code == 401) {
                val message = if (response.code == 429) AppErrors.MSG_RATE_LIMITED else AppErrors.MSG_UNAUTHORIZED
                AppExceptionMonitor.record(
                    AppErrors.HttpStatusException(response.code, message),
                    "NewPipe extractor HTTP ${response.code}"
                )
                throw AppErrors.HttpStatusException(response.code, message)
            }
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                response.body?.string().orEmpty(),
                response.request.url.toString()
            )
        }
    }

    companion object {
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        const val PLAYER_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}
