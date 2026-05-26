package io.homeassistant.companion.android.common.data.network

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import app.cash.turbine.test
import app.cash.turbine.turbineScope
import io.homeassistant.companion.android.testing.unit.ConsoleLogExtension
import io.mockk.CapturingSlot
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith

@OptIn(ExperimentalCoroutinesApi::class)
@ExtendWith(ConsoleLogExtension::class)
class LocationStateObserverImplTest {

    private val context: Context = mockk(relaxed = true)
    private lateinit var observer: LocationStateObserverImpl
    private lateinit var receiverSlot: CapturingSlot<BroadcastReceiver>

    @BeforeEach
    fun setup() {
        mockkStatic(ContextCompat::class)
        receiverSlot = slot()
        every {
            ContextCompat.registerReceiver(
                any<Context>(),
                capture(receiverSlot),
                any<IntentFilter>(),
                any<Int>(),
            )
        } returns null
    }

    @AfterEach
    fun tearDown() {
        unmockkAll()
    }

    private fun createObserver(testScope: TestScope) {
        observer = LocationStateObserverImpl(
            context,
            CoroutineScope(UnconfinedTestDispatcher(testScope.testScheduler)),
        )
    }

    @Test
    fun `Given observer when first subscriber collects then registers receiver and emits initial value`() = runTest {
        createObserver(this)

        observer.observeLocationState.test {
            awaitItem()
            verify {
                ContextCompat.registerReceiver(any<Context>(), any<BroadcastReceiver>(), any<IntentFilter>(), any<Int>())
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `Given observer when all subscribers cancel then unregisters receiver`() = runTest {
        createObserver(this)

        observer.observeLocationState.test {
            awaitItem()
            cancelAndIgnoreRemainingEvents()
        }

        verify { context.unregisterReceiver(receiverSlot.captured) }
    }

    @Test
    fun `Given two subscribers then registerReceiver is invoked only once`() = runTest {
        createObserver(this)

        turbineScope {
            val subscriber1 = observer.observeLocationState.testIn(backgroundScope)
            subscriber1.awaitItem()

            val subscriber2 = observer.observeLocationState.testIn(backgroundScope)
            subscriber2.awaitItem()

            verify(exactly = 1) {
                ContextCompat.registerReceiver(any<Context>(), any<BroadcastReceiver>(), any<IntentFilter>(), any<Int>())
            }

            subscriber1.cancelAndIgnoreRemainingEvents()
            verify(exactly = 0) {
                context.unregisterReceiver(any<BroadcastReceiver>())
            }

            subscriber2.cancelAndIgnoreRemainingEvents()
            verify(exactly = 1) {
                context.unregisterReceiver(receiverSlot.captured)
            }
        }
    }

    @Test
    fun `Given active subscription when receiver fires then emits`() = runTest {
        createObserver(this)

        observer.observeLocationState.test {
            awaitItem() // initial emission
            receiverSlot.captured.onReceive(context, mockk<Intent>(relaxed = true))
            awaitItem()
            cancelAndIgnoreRemainingEvents()
        }
    }
}
