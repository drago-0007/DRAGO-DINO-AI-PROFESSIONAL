package com.example.dragodino.automation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.net.toUri
import com.example.dragodino.core.ChromeCheckResult

/**
 * Checks genuine Google Chrome installation and attempts to launch the real chrome://dino page.
 * Never falls back to a clone, WebView simulation, or fake Dino implementation.
 */
object ChromeLauncher {
    const val CHROME_DINO_URL = "chrome://dino"

    val CHROME_PACKAGES = listOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary"
    )

    fun isChromePackage(packageName: String?): Boolean {
        return packageName != null && packageName in CHROME_PACKAGES
    }

    fun checkAvailability(context: Context): ChromeCheckResult {
        val pm = context.packageManager
        for (pkg in CHROME_PACKAGES) {
            try {
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
                val launchIntent = pm.getLaunchIntentForPackage(pkg)
                if (launchIntent != null) {
                    val directIntent = Intent(Intent.ACTION_VIEW, CHROME_DINO_URL.toUri()).apply {
                        setPackage(pkg)
                    }
                    val canDirect = directIntent.resolveActivity(pm) != null
                    val version = info.versionName ?: "installed"
                    val msg = if (canDirect) {
                        "Chrome $version detected ($pkg)"
                    } else {
                        "Chrome $version installed — direct chrome://dino intent blocked by Android; open Chrome & paste URL"
                    }
                    return ChromeCheckResult(
                        isInstalled = true,
                        packageName = pkg,
                        versionName = version,
                        canAttemptDirectDinoIntent = canDirect,
                        statusMessage = msg
                    )
                }
            } catch (_: PackageManager.NameNotFoundException) {
                // Check next Chrome channel
            }
        }
        return ChromeCheckResult(
            isInstalled = false,
            packageName = null,
            versionName = null,
            canAttemptDirectDinoIntent = false,
            statusMessage = "Google Chrome is not installed on this device"
        )
    }

    /**
     * Attempts to open chrome://dino in the real Chrome browser.
     * Returns a pair of (launchedSuccessfully, honestStatusMessage).
     */
    fun launchRealChromeDino(context: Context): Pair<Boolean, String> {
        val check = checkAvailability(context)
        if (!check.isInstalled || check.packageName == null) {
            return false to check.statusMessage
        }

        // First try direct chrome://dino VIEW intent targeted strictly at Chrome
        val directIntent = Intent(Intent.ACTION_VIEW, CHROME_DINO_URL.toUri()).apply {
            setPackage(check.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(directIntent)
            return true to "Opening $CHROME_DINO_URL in ${check.packageName}"
        } catch (_: Exception) {
            // Modern Chrome builds may reject external chrome:// deep links
        }

        // Safe honest fallback: copy URL and launch real Chrome directly
        copyDinoUrl(context)
        val launchIntent = context.packageManager.getLaunchIntentForPackage(check.packageName)
            ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            ?: return false to "Could not obtain launch intent for ${check.packageName}"

        return try {
            context.startActivity(launchIntent)
            true to "Launched Chrome. Android blocked chrome://dino deep-link — URL copied to clipboard, paste it into Chrome's address bar."
        } catch (ex: Exception) {
            false to "Failed to launch Chrome: ${ex.message ?: "Unknown error"}"
        }
    }

    fun copyDinoUrl(context: Context): Boolean {
        return try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            clipboard.setPrimaryClip(ClipData.newPlainText("Chrome Dino URL", CHROME_DINO_URL))
            true
        } catch (_: Exception) {
            false
        }
    }
}
