package com.loopsr.loopsr

import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {

    private val channelName = "com.loopsr/autoclicker"
    private var methodChannel: MethodChannel? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val channel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, channelName)
        methodChannel = channel

        AutoClickerAccessibilityService.onStateChanged = {
            runOnUiThread {
                methodChannel?.invokeMethod("onStateChanged", buildStatusMap())
            }
        }

        channel.setMethodCallHandler { call, result ->
            when (call.method) {
                "getStatus" -> {
                    result.success(buildStatusMap())
                }

                "openAccessibilitySettings" -> {
                    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(intent)
                    result.success(true)
                }

                "enableOverlay" -> {
                    val service = AutoClickerAccessibilityService.instance
                    if (service == null || !isAccessibilityServiceEnabled()) {
                        result.success(false)
                    } else {
                        service.showOverlay()
                        result.success(true)
                    }
                }

                "disableOverlay" -> {
                    AutoClickerAccessibilityService.instance?.hideOverlay()
                    result.success(true)
                }

                "updateConfig" -> {
                    val delayMs = (call.argument<Number>("commonDelayMs")?.toLong()) ?: 500L
                    val stopModeStr = call.argument<String>("stopMode") ?: "indefinitely"
                    val fixedTimeMs = (call.argument<Number>("fixedTimeMs")?.toLong()) ?: 300_000L
                    val applyToExisting = call.argument<Boolean>("applyToExisting") ?: true

                    val mode = if (stopModeStr == "fixedTime") {
                        StopMode.FIXED_TIME
                    } else {
                        StopMode.INDEFINITELY
                    }
                    AutoClickerAccessibilityService.instance?.applyConfigSettings(
                        newCommonDelayMs = delayMs,
                        newStopMode = mode,
                        newFixedTimeMs = fixedTimeMs,
                        applyToExisting = applyToExisting
                    )
                    result.success(true)
                }

                "updateAppearance" -> {
                    val targetDp = call.argument<Int>("targetSizeDp") ?: 44
                    val toolbarDp = call.argument<Int>("toolbarSizeDp") ?: 40
                    AutoClickerAccessibilityService.instance?.applyAppearanceSettings(targetDp, toolbarDp)
                    result.success(true)
                }

                "listConfigs" -> {
                    val list = ConfigStore.listConfigs(this).map { cfg ->
                        mapOf(
                            "name" to cfg.name,
                            "targetCount" to cfg.targets.size,
                            "commonDelayMs" to cfg.commonDelayMs,
                            "stopMode" to if (cfg.stopMode == StopMode.FIXED_TIME) "fixedTime" else "indefinitely",
                            "fixedTimeMs" to cfg.fixedTimeMs,
                        )
                    }
                    result.success(list)
                }

                "saveCurrentConfig" -> {
                    val name = call.argument<String>("name") ?: ""
                    val ok = AutoClickerAccessibilityService.instance?.saveCurrentConfig(name) ?: false
                    result.success(ok)
                }

                "loadConfig" -> {
                    val name = call.argument<String>("name") ?: ""
                    val service = AutoClickerAccessibilityService.instance
                    if (service == null || !isAccessibilityServiceEnabled()) {
                        result.success(false)
                    } else {
                        result.success(service.loadSavedConfig(name))
                    }
                }

                "deleteConfig" -> {
                    val name = call.argument<String>("name") ?: ""
                    ConfigStore.deleteConfig(this, name)
                    result.success(true)
                }

                else -> result.notImplemented()
            }
        }
    }

    override fun onDestroy() {
        AutoClickerAccessibilityService.onStateChanged = null
        super.onDestroy()
    }

    private fun buildStatusMap(): Map<String, Any> {
        val service = AutoClickerAccessibilityService.instance
        val enabled = service != null && isAccessibilityServiceEnabled()
        return mapOf(
            "accessibilityEnabled" to enabled,
            "overlayVisible" to (service?.isOverlayVisible ?: false),
            "isRunning" to (service?.isRunning ?: false),
            "commonDelayMs" to (service?.commonDelayMs ?: 500L),
            "stopMode" to if (service?.stopMode == StopMode.FIXED_TIME) "fixedTime" else "indefinitely",
            "fixedTimeMs" to (service?.fixedTimeMs ?: 300_000L),
            "targetSizeDp" to (service?.targetSizeDp ?: 44),
            "toolbarSizeDp" to (service?.toolbarSizeDp ?: 40),
            "targetCount" to (service?.targetCount() ?: 0),
        )
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expectedComponent = ComponentName(this, AutoClickerAccessibilityService::class.java)
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            val componentStr = splitter.next()
            val enabledComponent = ComponentName.unflattenFromString(componentStr)
            if (enabledComponent == expectedComponent) {
                return true
            }
        }
        return false
    }
}
