package com.example.musifly.streaming

import org.schabi.newpipe.extractor.NewPipe

/** Single process-wide NewPipeExtractor initialization shared by every importer. */
object ExtractorBootstrap {
    private val lock = Any()

    @Volatile
    private var initialized = false

    fun ensureInitialized() {
        if (initialized) return
        synchronized(lock) {
            if (!initialized) {
                try {
                    NewPipe.init(ExtractorDownloader(StreamResolverRepository.streamClient))
                    initialized = true
                } catch (error: Exception) {
                    throw IllegalStateException("NewPipe initialization failed: ${error.message ?: error.javaClass.simpleName}", error)
                }
            }
        }
    }
}
