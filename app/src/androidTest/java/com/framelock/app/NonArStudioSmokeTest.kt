package com.framelock.app

import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class NonArStudioSmokeTest {
    @Test fun studioOpensWithoutPlayServicesForAr() {
        val runner = InstrumentationRegistry.getInstrumentation()
        val automation = runner.uiAutomation
        val installed = ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand("pm path com.google.ar.core")
        ).bufferedReader().use { it.readText().contains("package:") }
        assumeTrue("Requires an image without Google Play Services for AR",!installed)

        val home = runner.startActivitySync(Intent(runner.targetContext,StudioActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        try {
            val deadline = SystemClock.elapsedRealtime() + 20_000
            var observed = emptyMap<String, Boolean>()
            var windowPackage: CharSequence? = null
            do {
                val root = automation.rootInActiveWindow
                windowPackage = root?.packageName
                if (root?.packageName == "com.android.systemui" &&
                    root.findAccessibilityNodeInfosByViewId("com.android.systemui:id/immersive_cling_title").isNotEmpty()) {
                    root.findAccessibilityNodeInfosByViewId("com.android.systemui:id/ok").firstOrNull()
                        ?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
                if (windowPackage == runner.targetContext.packageName && root != null) {
                    observed = buildMap { collectActions(root,this,true,false) }
                }
                if (observed["Open camera"] == true && observed["AR guide"] == false &&
                    observed["Rehearse without AR"] == true) {
                    assertFalse(home.isFinishing)
                    return
                }
                SystemClock.sleep(150)
            } while (SystemClock.elapsedRealtime() < deadline)
            fail("Studio actions were not available as expected. Window=$windowPackage, labels=$observed")
        } finally {
            runner.runOnMainSync { home.finish() }
        }
    }

    private fun collectActions(
        node: AccessibilityNodeInfo, actions: MutableMap<String, Boolean>, enabled: Boolean, clickable: Boolean
    ) {
        val subtreeEnabled = enabled && node.isEnabled
        val subtreeClickable = clickable || node.isClickable
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let {
            actions[it] = subtreeEnabled && subtreeClickable
        }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { collectActions(it,actions,subtreeEnabled,subtreeClickable) }
        }
    }
}
