package io.homeassistant.companion.android.common.data.network

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.shareIn

/**
 * Observes changes to the device's location provider state and exposes them
 * as a [SharedFlow]. The underlying [BroadcastReceiver] is shared across all
 * subscribers.
 *
 * All components that need to react to location-state changes must use this
 * shared observer instead of registering their own [BroadcastReceiver] for
 * [LocationManager.PROVIDERS_CHANGED_ACTION]. Android enforces a strict
 * per-app limit on registered receivers (1000) and crashes the process with
 * `IllegalStateException: Too many receivers` once that limit is exceeded.
 * Sharing a single receiver registration avoids hitting this limit.
 */
interface LocationStateObserver {
    /**
     * Emits [Unit] whenever the device's location-provider state changes
     * ([LocationManager.PROVIDERS_CHANGED_ACTION]). Replays the last emission
     * to new subscribers. The underlying [BroadcastReceiver] is registered
     * while there are active subscribers.
     */
    val observeLocationState: Flow<Unit>
}

@Singleton
internal class LocationStateObserverImpl @VisibleForTesting constructor(
    @param:ApplicationContext private val context: Context,
    private val scope: CoroutineScope,
) : LocationStateObserver {

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(context, CoroutineScope(SupervisorJob() + Dispatchers.Default))

    override val observeLocationState: Flow<Unit> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(Unit)
            }
        }

        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        // Emit initial state so newly-added subscribers immediately see the
        // current location state without waiting for the next system change.
        trySend(Unit)

        awaitClose {
            context.unregisterReceiver(receiver)
        }
    }.shareIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(),
        replay = 1,
    )
}
