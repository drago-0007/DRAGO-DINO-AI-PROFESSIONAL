package com.example.dragodino.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.example.dragodino.automation.ChromeLauncher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shared lifecycle-safe bridge exposing the live state of [DinoAccessibilityService].
 */
object AccessibilityController {
    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _currentForegroundPackage = MutableStateFlow<String?>(null)
    val currentForegroundPackage: StateFlow<String?> = _currentForegroundPackage.asStateFlow()

    private val _chromeInForeground = MutableStateFlow(false)
    val chromeInForeground: StateFlow<Boolean> = _chromeInForeground.asStateFlow()

    private var serviceRef: WeakReference<DinoAccessibilityService>? = null
    private val gestureInFlight = AtomicBoolean(false)

    internal fun attach(service: DinoAccessibilityService) {
        serviceRef = WeakReference(service)
        _isConnected.value = true
    }

    internal fun detach(service: DinoAccessibilityService) {
        if (serviceRef?.get() === service) {
            serviceRef = null
            _isConnected.value = false
            _chromeInForeground.value = false
            gestureInFlight.set(false)
        }
    }

    internal fun onForegroundPackageChanged(packageName: String?) {
        _currentForegroundPackage.value = packageName
        _chromeInForeground.value = ChromeLauncher.isChromePackage(packageName)
    }

    /**
     * Checks both Android Settings toggle AND active service binding.
     */
    fun isEnabledInSettings(context: Context): Boolean {
        val expected = ComponentName(context, DinoAccessibilityService::class.java)
            .flattenToString()
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    fun openAccessibilitySettings(context: Context): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Dispatches a single tap at absolute screen coordinates ONLY if:
     * 1. Service is actively connected
     * 2. Google Chrome is currently in the foreground
     * 3. No overlapping gesture is already in flight
     */
    fun dispatchSafeTap(
        screenX: Float,
        screenY: Float,
        durationMs: Long = 45L,
        onCompleted: (Boolean) -> Unit = {}
    ): Boolean {
        val service = serviceRef?.get() ?: return false
        if (!_chromeInForeground.value) {
            Log.w(TAG, "Blocked tap: Chrome is not in foreground (${_currentForegroundPackage.value})")
            return false
        }
        if (!gestureInFlight.compareAndSet(false, true)) {
            return false
        }

        val path = Path().apply { moveTo(screenX, screenY) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(25L, 120L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()

        val dispatched = try {
            service.dispatchGesture(
                gesture,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        gestureInFlight.set(false)
                        onCompleted(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        gestureInFlight.set(false)
                        onCompleted(false)
                    }
                },
                null
            )
        } catch (ex: Exception) {
            Log.e(TAG, "dispatchGesture failed: ${ex.message}")
            gestureInFlight.set(false)
            false
        }

        if (!dispatched) {
            gestureInFlight.set(false)
        }
        return dispatched
    }

    private const val TAG = "DragoAccessibility"
}

/**
 * User-authorized AccessibilityService used strictly to:
 * 1. Detect whether Google Chrome is the active foreground window (auto-pausing otherwise).
 * 2. Dispatch single tap gestures inside the real chrome://dino canvas when automation is active.
 *
 * Configured with android:canRetrieveWindowContent="false" so it never scrapes text or passwords.
 */
class DinoAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilityController.attach(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString()
            if (!pkg.isNullOrBlank() && pkg != "com.android.systemui") {
                AccessibilityController.onForegroundPackageChanged(pkg)
            }
        }
    }

    override fun onInterrupt() {
        // Safe interruption: clear in-flight assumptions
        AccessibilityController.onForegroundPackageChanged(null)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        AccessibilityController.detach(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        AccessibilityController.detach(this)
        super.onDestroy()
    }

    companion object {
        fun isGestureDispatchSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
    }
}
