package io.blockman.totpull

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.blockman.totpull.ui.MainActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

/**
 * Normal-mode (no Root, no Xposed) import sheet: extract-from-app rows must be disabled,
 * while Scan / File / Clipboard / Manual stay enabled.
 */
@RunWith(AndroidJUnit4::class)
class PermissionGatingUiTest {

    private lateinit var device: UiDevice

    @Before
    fun setUp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        device = UiDevice.getInstance(instrumentation)
        val context = instrumentation.targetContext
        Capabilities.markSetupDone(context)
        context.getSharedPreferences("capabilities", 0)
            .edit()
            .putInt("module_ready", 0)
            .commit()
        // Both answers come live from the device now, so normal mode cannot be faked.
        assumeTrue(
            "needs a device without root",
            Capabilities.detectRoot(context) != Capabilities.ROOT_GRANTED
        )
        assumeFalse("needs a device without Xposed", HookStatus.isServiceBound())
        grantRuntimePermission(Manifest.permission.POST_NOTIFICATIONS)
        grantRuntimePermission(Manifest.permission.CAMERA)

        device.pressHome()
        val intent = Intent(context, MainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)
        assertTrue(
            "TOTPull did not appear",
            device.wait(Until.hasObject(By.pkg("io.blockman.totpull")), 15_000)
        )
        dismissPermissionDialogs()
        if (!device.wait(Until.hasObject(By.desc("+")), 4_000)) {
            val codes = device.findObject(By.text("Codes"))
                ?: device.findObject(By.text("验证码"))
            codes?.click()
        }
        val foundAdd = device.wait(Until.hasObject(By.desc("+")), 15_000)
        if (!foundAdd) {
            val dump = ByteArrayOutputStream()
            device.dumpWindowHierarchy(dump)
            throw AssertionError("'+' button missing. Hierarchy:\n$dump")
        }
    }

    private fun grantRuntimePermission(permission: String) {
        if (Build.VERSION.SDK_INT < 23) {
            return
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        if (instrumentation.targetContext.checkSelfPermission(permission)
            != PackageManager.PERMISSION_GRANTED
        ) {
            instrumentation.uiAutomation.grantRuntimePermission(
                instrumentation.targetContext.packageName, permission
            )
        }
    }

    private fun dismissPermissionDialogs() {
        val allow = device.findObject(By.text("Allow"))
            ?: device.findObject(By.text("允许"))
            ?: device.findObject(By.textContains("While using"))
        allow?.click()
    }

    @Test
    fun importSheetDisablesExtractTargetsAndKeepsUnprivilegedTilesEnabled() {
        val add = device.findObject(By.desc("+"))
        assertNotNull(add)
        add.click()

        val scan = waitForText("Scan QR code", "扫码导入")
        val file = waitForText("Import from file", "从文件导入")
        val paste = waitForText("Paste from clipboard", "从剪贴板导入")
        val manual = waitForText("New entry", "新建条目")
        assertTrue("scan tile missing", scan)
        assertTrue("file tile missing", file)
        assertTrue("paste tile missing", paste)
        assertTrue("manual tile missing", manual)

        val scanNode = device.findObject(By.text("Scan QR code"))
            ?: device.findObject(By.text("扫码导入"))
        assertNotNull(scanNode)
        assertTrue("scan tile should stay enabled", scanNode.isEnabled)
        val fileNode = device.findObject(By.text("Import from file"))
            ?: device.findObject(By.text("从文件导入"))
        assertNotNull(fileNode)
        assertTrue("file tile should stay enabled", fileNode.isEnabled)

        assertTrue(device.hasObject(By.text("From an app")) || device.hasObject(By.text("从应用导入")))

        val labels = listOf(
            "Riot Mobile", "Steam", "Google Authenticator", "Aegis",
            "Microsoft Authenticator", "FreeOTP", "FreeOTP+", "2FAS", "Authy", "andOTP"
        )
        var seen = 0
        for (label in labels) {
            var node = device.findObject(By.descContains(label))
                ?: device.findObject(By.text(label))
            if (node == null) {
                device.swipe(
                    device.displayWidth / 2,
                    (device.displayHeight * 0.72).toInt(),
                    device.displayWidth / 2,
                    (device.displayHeight * 0.38).toInt(),
                    12
                )
                node = device.findObject(By.descContains(label))
                    ?: device.findObject(By.text(label))
            }
            if (node == null) {
                continue
            }
            seen++
            val row = if (node.isClickable || !node.isEnabled) node else (node.parent ?: node)
            assertFalse("$label should be disabled in normal mode", row.isEnabled && row.isClickable)
        }
        assertTrue("expected extract target labels on the import sheet", seen >= 1)

        val hint = device.hasObject(By.textContains("Not installed"))
                || device.hasObject(By.textContains("未安装"))
                || device.hasObject(By.textContains("Requires Xposed"))
                || device.hasObject(By.textContains("需要 Xposed"))
        assertTrue("expected a disabled-state hint on extract rows", hint)
    }

    private fun waitForText(english: String, chinese: String): Boolean {
        return device.wait(Until.hasObject(By.text(english)), 8_000)
                || device.wait(Until.hasObject(By.text(chinese)), 2_000)
    }
}
