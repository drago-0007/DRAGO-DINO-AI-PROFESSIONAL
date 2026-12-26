package com.example.dragodino.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.example.dragodino.automation.ChromeLauncher
import com.example.dragodino.core.AccessibilityLinkState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Shared lifecycle-safe bridge exposing the live state of [DinoAccessibilityService].
 */
object AccessibilityController {
    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _linkState = MutableStateFlow(AccessibilityLinkState.PERMISSION_REQUIRED)
    val linkState: StateFlow<AccessibilityLinkState> = _linkState.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _chromeInForeground = MutableStateFlow(false)
    val chromeInForeground: StateFlow<Boolean> = _chromeInForeground.asStateFlow()

    private var serviceRef: WeakReference<DinoAccessibilityService>? = null
    private val sessionActive = AtomicBoolean(false)
    private val gestureInFlight = AtomicBoolean(false)
    private val gestureStartedAtMs = AtomicLong(0L)
    private var everConnected = false

    private const val GESTURE_WATCHDOG_MS = 600L

    /**
     * Enables or disables gesture dispatch strictly for the lifetime of an explicitly started,
     * unpaused Chrome Dino automation session.
     */
    fun setSessionActive(active: Boolean) {
        sessionActive.set(active)
        if (!active) {
            clearGestureLock()
        }
    }

    internal fun isSessionActive(): Boolean = sessionActive.get()

    internal fun attach(service: DinoAccessibilityService) {
        serviceRef = WeakReference(service)
        everConnected = true
        _isConnected.value = true
        _linkState.value = AccessibilityLinkState.CONNECTED
        _lastError.value = null
    }

    internal fun detach(service: DinoAccessibilityService, fromInterrupt: Boolean = false) {
        if (serviceRef?.get() === service || fromInterrupt) {
            if (serviceRef?.get() === service) {
                serviceRef = null
            }
            _isConnected.value = false
            _chromeInForeground.value = false
            sessionActive.set(false)
            clearGestureLock()
            _linkState.value = if (everConnected) {
                AccessibilityLinkState.DISCONNECTED
            } else {
                AccessibilityLinkState.PERMISSION_REQUIRED
            }
            if (fromInterrupt) {
                _lastError.value = "Accessibility service was interrupted by Android."
            }
        }
    }

    internal fun onForegroundPackageChanged(packageName: String?) {
        // Store only the Chrome boolean; never retain or log names of other apps.
        _chromeInForeground.value = ChromeLauncher.isChromePackage(packageName)
    }

    internal fun clearGestureLock() {
        gestureInFlight.set(false)
        gestureStartedAtMs.set(0L)
    }

    /**
     * Evaluates accurate, honest AccessibilityService link state based on API support,
     * Android Settings toggle, and actual live service binding.
     */
    fun evaluateLinkState(context: Context): AccessibilityLinkState {
        if (!DinoAccessibilityService.isGestureDispatchSupported()) {
            return AccessibilityLinkState.UNAVAILABLE
        }
        if (_isConnected.value && serviceRef?.get() != null) {
            return AccessibilityLinkState.CONNECTED
        }
        if (_lastError.value != null) {
            return AccessibilityLinkState.ERROR
        }
        val enabled = isEnabledInSettings(context)
        return when {
            enabled -> AccessibilityLinkState.CONNECTING
            everConnected -> AccessibilityLinkState.DISCONNECTED
            else -> AccessibilityLinkState.PERMISSION_REQUIRED
        }
    }

    /**
     * Matches both short (`.Class`) and full (`pkg.Class`) flattened ComponentNames stored
     * by different Android OEMs in Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES.
     */
    fun isEnabledInSettings(context: Context): Boolean {
        val expected = ComponentName(context, DinoAccessibilityService::class.java)
        val enabled = try {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
        } catch (_: Exception) {
            return false
        } ?: return false
        return matchesEnabledServicesList(enabled, expected)
    }

    internal fun matchesEnabledServicesList(
        enabledSetting: String,
        expected: ComponentName
    ): Boolean {
        if (enabledSetting.isBlank()) return false
        return enabledSetting.split(':').any { entry ->
            val trimmed = entry.trim()
            val parsed = ComponentName.unflattenFromString(trimmed)
            parsed != null &&
                parsed.packageName == expected.packageName &&
                parsed.className == expected.className
        }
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
     * 2. An explicit user-started Chrome Dino session is active and unpaused
     * 3. Google Chrome is currently in the foreground
     * 4. No overlapping gesture is already in flight (with stale-callback watchdog recovery)
     */
    fun dispatchSafeTap(
        screenX: Float,
        screenY: Float,
        durationMs: Long = 45L,
        nowMs: Long = System.currentTimeMillis(),
        onCompleted: (Boolean) -> Unit = {}
    ): Boolean {
        val service = serviceRef?.get() ?: return false
        if (!sessionActive.get()) {
            Log.w(TAG, "Blocked tap: no active automation session")
            return false
        }
        if (!_chromeInForeground.value) {
            Log.w(TAG, "Blocked tap: Chrome is not in foreground")
            return false
        }

        // Guard against rare OEM ROM bug where GestureResultCallback is never invoked
        if (gestureInFlight.get()) {
            val elapsed = nowMs - gestureStartedAtMs.get()
            if (elapsed > GESTURE_WATCHDOG_MS) {
                Log.w(TAG, "Clearing stale gesture lock after ${elapsed}ms")
                clearGestureLock()
            } else {
                return false
            }
        }

        if (!gestureInFlight.compareAndSet(false, true)) {
            return false
        }
        gestureStartedAtMs.set(nowMs)

        val safeX = screenX.coerceAtLeast(1f)
        val safeY = screenY.coerceAtLeast(1f)
        val path = Path().apply { moveTo(safeX, safeY) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(25L, 120L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()

        val dispatched = try {
            service.dispatchGesture(
                gesture,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        clearGestureLock()
                        onCompleted(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        clearGestureLock()
                        onCompleted(false)
                    }
                },
                null
            )
        } catch (ex: Exception) {
            Log.e(TAG, "dispatchGesture failed: ${ex.message}")
            _lastError.value = "Gesture dispatch error: ${ex.message ?: "unknown"}"
            clearGestureLock()
            false
        }

        if (!dispatched) {
            clearGestureLock()
        }
        return dispatched
    }

    internal fun resetForTesting() {
        serviceRef = null
        everConnected = false
        sessionActive.set(false)
        _isConnected.value = false
        _linkState.value = AccessibilityLinkState.PERMISSION_REQUIRED
        _lastError.value = null
        _chromeInForeground.value = false
        clearGestureLock()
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

    override fun onRebind(intent: Intent?) {
        super.onRebind(intent)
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
        AccessibilityController.onForegroundPackageChanged(null)
        AccessibilityController.clearGestureLock()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        AccessibilityController.detach(this)
        return true // allow onRebind if Android re-attaches without recreating
    }

    override fun onDestroy() {
        AccessibilityController.detach(this)
        super.onDestroy()
    }

    companion object {
        // minSdk is 24 (Android 7.0), where dispatchGesture() is always available.
        fun isGestureDispatchSupported(): Boolean = true
    }
}
