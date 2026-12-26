package com.example.dragodino

import android.content.ComponentName
import android.content.Context
import android.content.res.XmlResourceParser
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.dragodino.accessibility.AccessibilityController
import com.example.dragodino.accessibility.DinoAccessibilityService
import com.example.dragodino.core.AccessibilityLinkState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AccessibilityControllerTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AccessibilityController.resetForTesting()
    }

    @After
    fun tearDown() {
        AccessibilityController.resetForTesting()
    }

    @Test
    fun `matchesEnabledServicesList handles full short and unrelated component names`() {
        val expected = ComponentName(context.packageName, DinoAccessibilityService::class.java.name)
        val full = expected.flattenToString()
        val short = expected.flattenToShortString()

        assertTrue(AccessibilityController.matchesEnabledServicesList(full, expected))
        assertTrue(AccessibilityController.matchesEnabledServicesList(short, expected))
        assertTrue(
            AccessibilityController.matchesEnabledServicesList(
                "com.other.app/.SomeService: $short :com.third/.Svc",
                expected
            )
        )
        assertFalse(
            AccessibilityController.matchesEnabledServicesList(
                "com.other.app/com.example.dragodino.accessibility.DinoAccessibilityService",
                expected
            )
        )
        assertFalse(AccessibilityController.matchesEnabledServicesList("   ", expected))
    }

    @Test
    fun `evaluateLinkState reports accurate states across lifecycle`() {
        // Fresh state: not enabled in settings and never connected
        assertEquals(
            AccessibilityLinkState.PERMISSION_REQUIRED,
            AccessibilityController.evaluateLinkState(context)
        )

        // Live attach -> CONNECTED
        val service = DinoAccessibilityService()
        AccessibilityController.attach(service)
        assertEquals(
            AccessibilityLinkState.CONNECTED,
            AccessibilityController.evaluateLinkState(context)
        )

        // Detach after prior connection -> DISCONNECTED
        AccessibilityController.detach(service)
        assertEquals(
            AccessibilityLinkState.DISCONNECTED,
            AccessibilityController.evaluateLinkState(context)
        )

        // Interrupted detach -> ERROR
        AccessibilityController.attach(service)
        AccessibilityController.detach(service, fromInterrupt = true)
        assertEquals(
            AccessibilityLinkState.ERROR,
            AccessibilityController.evaluateLinkState(context)
        )
    }

    @Test
    fun `dispatchSafeTap refuses gestures when disconnected or Chrome is backgrounded`() {
        assertFalse(AccessibilityController.dispatchSafeTap(100f, 100f))

        val service = DinoAccessibilityService()
        AccessibilityController.attach(service)
        // Chrome is NOT in foreground yet
        assertFalse(AccessibilityController.dispatchSafeTap(100f, 100f))
    }

    @Test
    fun `accessibility_service_config disables window content retrieval and event flooding`() {
        val parser: XmlResourceParser = context.resources.getXml(R.xml.accessibility_service_config)
        var eventTypesAttr: String? = null
        var canPerformGesturesAttr: String? = null
        var canRetrieveWindowContentAttr: String? = null

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "accessibility-service") {
                val ns = "http://schemas.android.com/apk/res/android"
                eventTypesAttr = parser.getAttributeValue(ns, "accessibilityEventTypes")
                canPerformGesturesAttr = parser.getAttributeValue(ns, "canPerformGestures")
                canRetrieveWindowContentAttr = parser.getAttributeValue(ns, "canRetrieveWindowContent")
                break
            }
            event = parser.next()
        }
        parser.close()

        assertEquals("true", canPerformGesturesAttr)
        assertEquals("false", canRetrieveWindowContentAttr)
        // Ensure noisy typeWindowContentChanged is not subscribed
        assertTrue(
            "Expected only window-state event type, got: $eventTypesAttr",
            eventTypesAttr != null && !eventTypesAttr.contains("typeWindowContentChanged")
        )
    }
}
