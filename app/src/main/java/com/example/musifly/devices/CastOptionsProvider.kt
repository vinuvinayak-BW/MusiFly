package com.example.musifly.devices

import android.content.Context
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.cast.CastMediaControlIntent

/**
 * Provides Cast configuration. The default Google media receiver is used so casting works
 * out of the box; replace R.string.cast_receiver_application_id with a custom receiver
 * application id when one is registered in the Cast developer console.
 */
class MusiflyCastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions {
        val receiverId = runCatching {
            context.getString(com.example.musifly.R.string.cast_receiver_application_id)
        }.getOrNull()?.takeIf { it.isNotBlank() && !it.startsWith("CC1AD845") }
            ?: CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID
        return CastOptions.Builder()
            .setReceiverApplicationId(receiverId)
            .build()
    }

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}
