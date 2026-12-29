package com.example.musifly.devices

import android.content.Context
import com.google.android.gms.wearable.Wearable

/** Pushes now-playing state to connected Wear OS nodes over the Wearable MessageClient. */
class WearStatePublisher(context: Context) {
    private val appContext = context.applicationContext

    fun publish(state: WearPlaybackState) {
        val payload = WearProtocol.encodeState(state).toByteArray(Charsets.UTF_8)
        runCatching {
            val nodeClient = Wearable.getNodeClient(appContext)
            val messageClient = Wearable.getMessageClient(appContext)
            val nodesTask = nodeClient.connectedNodes
            nodesTask.addOnSuccessListener { nodes ->
                nodes.forEach { node ->
                    runCatching {
                        messageClient.sendMessage(node.id, WearProtocol.PATH_STATE, payload)
                    }
                }
            }
            nodesTask.addOnFailureListener { }
        }
    }
}
