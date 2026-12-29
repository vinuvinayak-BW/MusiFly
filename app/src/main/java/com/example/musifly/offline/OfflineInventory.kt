package com.example.musifly.offline

import android.content.Context
import androidx.media3.common.util.UnstableApi
import com.example.musifly.data.MusiflyDatabase
import com.example.musifly.data.OfflineCachedTrackEntity
import com.example.musifly.data.OfflineTrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

data class OfflineSnapshot(
    val localTracks: List<OfflineCachedTrackEntity> = emptyList(),
    val cachedTracks: List<OfflineCachedTrackEntity> = emptyList(),
    val downloads: List<OfflineTrackEntity> = emptyList(),
    val usedBytes: Long = 0
) {
    val count get() = cachedTracks.size + downloads.size
}

@UnstableApi
fun offlineInventory(context: Context) = combine(
    MusiflyDatabase.get(context).offlineCacheDao().observeAll(),
    MusiflyDatabase.get(context).offlineTrackDao().observeAll(),
    flow { while (true) { emit(Unit); delay(2000) } }
) { local, downloads, _ ->
    val manager = OfflineCacheManager.getOrNull(context)
    val directory = java.io.File(context.filesDir, "offline_audio")
    OfflineSnapshot(
        local, if (manager == null) emptyList() else local.filter(manager::isComplete),
        downloads.filter { java.io.File(directory, "${it.fileName}.mfl").let { file ->
            file.isFile && file.length() == it.sizeBytes
        } },
        manager?.cache?.cacheSpace ?: 0L
    )
}.flowOn(Dispatchers.IO)
