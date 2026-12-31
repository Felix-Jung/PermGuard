package com.permguard.app

import com.permguard.app.data.ActivityStatsStore
import com.permguard.app.data.TrackerAnalytics
import com.permguard.app.data.UpdateChecker
import com.permguard.app.noir.DomainClass
import com.permguard.app.noir.Domains
import com.permguard.app.noir.Rules
import com.permguard.app.noir.Urls
import com.permguard.app.root.ScopeCheckState
import com.permguard.app.root.XposedScopeController
import com.permguard.app.root.XposedScopeStatus
import com.permguard.app.data.HookEventArchive
import com.permguard.app.noir.ActionType
import com.permguard.app.noir.Advisor
import com.permguard.app.noir.AppAuditResult
import com.permguard.app.noir.Category
import com.permguard.app.noir.Classifier
import com.permguard.app.noir.DataType
import com.permguard.app.noir.Exposure
import com.permguard.app.noir.NoirScanStore
import com.permguard.app.noir.Recommendation
import com.permguard.app.noir.ScanSummary
import com.permguard.app.noir.Trackers
import com.permguard.app.ui.buildNoirReportText
import com.permguard.app.xposed.NetworkRuleMatcher
import com.permguard.app.data.AttentionKind
import com.permguard.app.data.PlaceNameResolver
import com.permguard.app.data.PolicyStore
import com.permguard.app.data.StatsRange
import com.permguard.app.data.UndoHistoryStore
import com.permguard.app.model.GeoCoordConverter
import com.permguard.app.model.MapTileSource
import com.permguard.app.model.PermCatalog
import com.permguard.app.model.PermCategory
import com.permguard.app.model.PermConfig
import com.permguard.app.model.PermEvent
import com.permguard.app.model.PermMode
import com.permguard.app.model.PermTemplate
import com.permguard.app.root.ActiveBackend
import com.permguard.app.root.AppManagerController
import com.permguard.app.root.AppOpsController
import com.permguard.app.root.CapabilitySnapshot
import com.permguard.app.root.FirewallController
import com.permguard.app.root.NetworkBlockRule
import com.permguard.app.root.PrivilegeMode
import com.permguard.app.root.PrivilegedShell
import com.permguard.app.xposed.AppMotionSensorHook
import com.permguard.app.xposed.SystemPolicyEngine
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class PermGuardUnitTest {

    @After
    fun tearDown() {
        SystemPolicyEngine.resetForTesting()
    }

    @Test
    fun normalizeOpName_handlesAndroidFormats() {
        assertEquals("FINE_LOCATION", PermCatalog.normalizeOpName("android:fine_location"))
        assertEquals("FINE_LOCATION", PermCatalog.normalizeOpName("OP_ACCESS_FINE_LOCATION"))
        assertEquals("READ_CLIPBOARD", PermCatalog.normalizeOpName("read_clipboard"))
        assertEquals("POST_NOTIFICATION", PermCatalog.normalizeOpName("POST_NOTIFICATIONS"))
        assertEquals("MONITOR_LOCATION", PermCatalog.normalizeOpName("MONITOR_HIGH_POWER_LOCATION"))
        assertEquals("FINE_LOCATION", PermCatalog.normalizeOpName("android:gps"))
        assertEquals("READ_MEDIA_IMAGES", PermCatalog.normalizeOpName("android:read_media_visual_user_selected"))
        assertEquals("精确定位 (GPS)", PermCatalog.labelForOp("GPS"))
        assertEquals("读取相册图片", PermCatalog.labelForOp("READ_MEDIA_VISUAL_USER_SELECTED"))
        assertEquals("设备 Android ID", PermCatalog.labelForOp("ANDROID_ID"))
    }

    @Test
    fun permMode_fromWireParsesAllModes() {
        assertEquals(PermMode.ALLOW, PermMode.fromWire("allow"))
        assertEquals(PermMode.FOREGROUND, PermMode.fromWire("foreground"))
        assertEquals(PermMode.IGNORE, PermMode.fromWire("ignore"))
        assertEquals(PermMode.DENY, PermMode.fromWire("deny"))
        assertEquals(PermMode.DENY, PermMode.fromWire("errored"))
        assertEquals(PermMode.DEFAULT, PermMode.fromWire("unknown"))
        assertEquals(PermMode.DEFAULT, PermMode.fromWire(null))
    }

    @Test
    fun builtInTemplates_referenceValidCatalogOps() {
        PermCatalog.BUILT_IN_TEMPLATES.forEach { tpl ->
            assertTrue("Template ${tpl.id} should not be empty", tpl.rules.isNotEmpty())
            tpl.rules.keys.forEach { op ->
                assertTrue("Unknown op $op in ${tpl.id}", PermCatalog.BY_OP.containsKey(op))
            }
        }
    }

    @Test
    fun systemPolicyEngine_protectsCorePackages() {
        assertTrue(SystemPolicyEngine.isProtectedPackage("android", 1000))
        assertTrue(SystemPolicyEngine.isProtectedPackage("com.android.systemui", 10050))
        assertTrue(SystemPolicyEngine.isProtectedPackage("com.permguard.app", 10200))
        assertTrue(SystemPolicyEngine.isProtectedPackage("com.android.providers.media", 10123))
        assertTrue(SystemPolicyEngine.isProtectedPackage("com.example.sys", 1000))
        assertFalse(SystemPolicyEngine.isProtectedPackage("com.example.shop", 10250))
    }

    @Test
    fun strictBackgroundMode_blocksSensitiveOpsInBackgroundUnlessAllow() {
        val pkg = "com.example.shop"
        val uid = 10250
        SystemPolicyEngine.setSnapshotForTesting(
            SystemPolicyEngine.PolicySnapshot(
                strictBackgroundMode = true,
                appRules = mapOf(
                    pkg to mapOf("CAMERA" to PermMode.ALLOW)
                )
            )
        )

        // Background process state (e.g. 10 = cached/service > threshold 3)
        SystemPolicyEngine.updateUidProcState(uid, 10)

        assertEquals(
            SystemPolicyEngine.Action.FG_BLOCK,
            SystemPolicyEngine.evaluate(pkg, uid, "READ_CLIPBOARD").action
        )
        assertEquals(
            SystemPolicyEngine.Action.FG_BLOCK,
            SystemPolicyEngine.evaluate(pkg, uid, "FINE_LOCATION").action
        )
        assertEquals(
            SystemPolicyEngine.Action.FG_BLOCK,
            SystemPolicyEngine.evaluate(pkg, uid, "COARSE_LOCATION").action
        )
        assertEquals(
            SystemPolicyEngine.Action.FG_BLOCK,
            SystemPolicyEngine.evaluate(pkg, uid, "RECORD_AUDIO").action
        )
        // Explicit ALLOW overrides strictBackgroundMode
        assertEquals(
            SystemPolicyEngine.Action.ALLOW,
            SystemPolicyEngine.evaluate(pkg, uid, "CAMERA").action
        )
        // Non-strict-bg op remains NONE when DEFAULT
        assertEquals(
            SystemPolicyEngine.Action.NONE,
            SystemPolicyEngine.evaluate(pkg, uid, "READ_CONTACTS").action
        )

        // Foreground process state (2 = PROCESS_STATE_TOP) allows DEFAULT ops
        SystemPolicyEngine.updateUidProcState(uid, 2)
        assertEquals(
            SystemPolicyEngine.Action.NONE,
            SystemPolicyEngine.evaluate(pkg, uid, "READ_CLIPBOARD").action
        )
        assertEquals(
            SystemPolicyEngine.Action.NONE,
            SystemPolicyEngine.evaluate(pkg, uid, "FINE_LOCATION").action
        )
    }

    @Test
    fun fakeAndroidId_isDeterministicAndValidHex() {
        val id1 = SystemPolicyEngine.generateFakeAndroidId("com.example.shop")
        val id2 = SystemPolicyEngine.generateFakeAndroidId("com.example.shop")
        val idOther = SystemPolicyEngine.generateFakeAndroidId("com.example.chat")

        assertEquals(16, id1.length)
        assertTrue("Fake Android ID must be lowercase hex: $id1", id1.matches(Regex("^[0-9a-f]{16}$")))
        assertEquals(id1, id2)
        assertNotEquals(id1, idOther)
    }

    @Test
    fun declaredPermissions_matchesSpecAccurately() {
        val declared = setOf(
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.CAMERA",
            "android.permission.QUERY_ALL_PACKAGES",
            "android.permission.PACKAGE_USAGE_STATS",
            "android.permission.SYSTEM_ALERT_WINDOW"
        )

        assertTrue(PermCatalog.BY_OP.getValue("FINE_LOCATION").isDeclaredIn(declared))
        assertTrue(PermCatalog.BY_OP.getValue("CAMERA").isDeclaredIn(declared))
        assertTrue(PermCatalog.BY_OP.getValue("GET_INSTALLED_APPS").isDeclaredIn(declared))
        assertTrue(PermCatalog.BY_OP.getValue("GET_USAGE_STATS").isDeclaredIn(declared))
        assertTrue(PermCatalog.BY_OP.getValue("SYSTEM_ALERT_WINDOW").isDeclaredIn(declared))

        // GET_INSTALLED_APPS also matches custom GET_INSTALLED_APPS permission
        assertTrue(
            PermCatalog.BY_OP.getValue("GET_INSTALLED_APPS")
                .isDeclaredIn(setOf("com.android.permission.GET_INSTALLED_APPS"))
        )

        // Undeclared / non-manifest ops return false
        assertFalse(PermCatalog.BY_OP.getValue("READ_SMS").isDeclaredIn(declared))
        assertFalse(PermCatalog.BY_OP.getValue("READ_CLIPBOARD").isDeclaredIn(declared))
        assertFalse(PermCatalog.BY_OP.getValue("WRITE_CLIPBOARD").isDeclaredIn(declared))
        assertFalse(PermCatalog.BY_OP.getValue("FINE_LOCATION").isDeclaredIn(emptySet()))
    }

    @Test
    fun permCatalog_riskWeightsAreValidAndMeaningful() {
        PermCatalog.ALL_SPECS.forEach { spec ->
            assertTrue(
                "riskWeight for ${spec.op} must be in 1..3 but was ${spec.riskWeight}",
                spec.riskWeight in 1..3
            )
        }
        assertEquals(3, PermCatalog.BY_OP.getValue("GET_INSTALLED_APPS").riskWeight)
        assertEquals(3, PermCatalog.BY_OP.getValue("READ_CLIPBOARD").riskWeight)
        assertEquals(3, PermCatalog.BY_OP.getValue("FINE_LOCATION").riskWeight)
        assertEquals(3, PermCatalog.BY_OP.getValue("CAMERA").riskWeight)
        assertEquals(3, PermCatalog.BY_OP.getValue("RECORD_AUDIO").riskWeight)
        assertEquals(1, PermCatalog.BY_OP.getValue("POST_NOTIFICATION").riskWeight)
    }

    @Test
    fun permConfig_deserializesLegacyJsonWithNewDefaults() {
        val legacyJson = """{"version":1,"logAllAccess":true,"autoApplyNewApps":true}"""
        val decoded = Json { ignoreUnknownKeys = true }.decodeFromString<PermConfig>(legacyJson)
        assertTrue(decoded.logAllAccess)
        assertTrue(decoded.autoApplyNewApps)
        assertFalse(decoded.strictBackgroundMode)
        assertFalse(decoded.fakeLocationEnabled)
        assertEquals(39.9042, decoded.fakeLatitude, 0.0001)
        assertEquals(116.4074, decoded.fakeLongitude, 0.0001)
        assertEquals("", decoded.fakeLocationName)
        assertTrue(decoded.fakeLocationPackages.isEmpty())
        assertTrue(decoded.spoofAndroidIdPackages.isEmpty())
        assertTrue(decoded.customAndroidIds.isEmpty())
        assertFalse(decoded.motionSensorPrecisionOnly)
        assertEquals("system", decoded.themeMode)
        assertEquals("auto", decoded.privilegeMode)
        assertTrue(decoded.blockedWifiPackages.isEmpty())
        assertTrue(decoded.blockedMobilePackages.isEmpty())
        assertFalse(decoded.appLockEnabled)
        assertTrue(decoded.whitelistPackages.isEmpty())
        assertEquals(30, decoded.statsRetentionDays)
    }

    @Test
    fun spoofingHelpers_respectPackagesFlagsAndProtection() {
        SystemPolicyEngine.setSnapshotForTesting(
            SystemPolicyEngine.PolicySnapshot(
                fakeLocationEnabled = true,
                fakeLocationPackages = setOf("com.example.map"),
                spoofAndroidIdPackages = setOf("com.example.shop", "com.android.systemui")
            )
        )

        val ignoreDecision = SystemPolicyEngine.Decision(
            SystemPolicyEngine.Action.IGNORE,
            PermMode.IGNORE,
            shouldLog = true
        )
        val allowDecision = SystemPolicyEngine.Decision(
            SystemPolicyEngine.Action.ALLOW,
            PermMode.FOREGROUND,
            shouldLog = false
        )
        val denyDecision = SystemPolicyEngine.Decision(
            SystemPolicyEngine.Action.DENY,
            PermMode.DENY,
            shouldLog = true
        )

        // Global fakeLocationEnabled = true spoofs foreground/allowed/ignored 3rd-party apps, but respects DENY and protected pkgs
        assertTrue(SystemPolicyEngine.shouldSpoofLocation("com.example.map", 10200, null))
        assertTrue(SystemPolicyEngine.shouldSpoofLocation("com.example.other", 10201, allowDecision))
        assertTrue(SystemPolicyEngine.shouldSpoofLocation("com.example.other", 10201, ignoreDecision))
        assertFalse(SystemPolicyEngine.shouldSpoofLocation("com.example.other", 10201, denyDecision))
        assertFalse(SystemPolicyEngine.shouldSpoofLocation("android", 1000, ignoreDecision))
        assertTrue(SystemPolicyEngine.isGlobalFakeLocationEnabled())

        // Per-app mode (fakeLocationEnabled = false): only fakeLocationPackages spoofed
        SystemPolicyEngine.setSnapshotForTesting(
            SystemPolicyEngine.PolicySnapshot(
                fakeLocationEnabled = false,
                fakeLocationPackages = setOf("com.example.map"),
                spoofAndroidIdPackages = setOf("com.example.shop", "com.android.systemui")
            )
        )
        assertFalse(SystemPolicyEngine.isGlobalFakeLocationEnabled())
        assertTrue(SystemPolicyEngine.shouldSpoofLocation("com.example.map", 10200, allowDecision))
        assertFalse(SystemPolicyEngine.shouldSpoofLocation("com.example.other", 10201, allowDecision))
        assertFalse(SystemPolicyEngine.shouldSpoofLocation("com.example.other", 10201, ignoreDecision))
        assertFalse(SystemPolicyEngine.shouldSpoofLocation("com.example.map", 10200, denyDecision))

        assertTrue(SystemPolicyEngine.shouldSpoofAndroidId("com.example.shop", 10200))
        assertFalse(SystemPolicyEngine.shouldSpoofAndroidId("com.example.other", 10201))
        assertFalse(SystemPolicyEngine.shouldSpoofAndroidId("com.android.systemui", 10050))
    }

    @Test
    fun appOpsRuleCommands_neverEmitPmGrantForTwoLayerModes() {
        val pkg = "com.example.shop"
        val fineLoc = PermCatalog.BY_OP.getValue("FINE_LOCATION")
        val camera = PermCatalog.BY_OP.getValue("CAMERA")
        val clipboard = PermCatalog.BY_OP.getValue("READ_CLIPBOARD")

        // Ungranted runtime permissions: ALLOW / FOREGROUND / IGNORE must be no-op (no pm grant, no uid op mutation)
        listOf(PermMode.ALLOW, PermMode.FOREGROUND, PermMode.IGNORE).forEach { mode ->
            val cmdLoc = AppOpsController.buildRuleCommandsForTest(pkg, fineLoc, mode, isRuntimeGranted = false)
            val cmdCam = AppOpsController.buildRuleCommandsForTest(pkg, camera, mode, isRuntimeGranted = false)
            assertFalse("Must never emit pm grant for $mode (ungranted)", cmdLoc.contains("pm grant"))
            assertFalse("Must never emit pm grant for $mode (ungranted)", cmdCam.contains("pm grant"))
            assertEquals("Ungranted runtime perm for $mode should be no-op", "", cmdLoc)
            assertEquals("Ungranted runtime perm for $mode should be no-op", "", cmdCam)
        }

        // Granted runtime permissions: ALLOW / FOREGROUND / IGNORE set AppOps without pm grant
        listOf(PermMode.ALLOW, PermMode.FOREGROUND, PermMode.IGNORE).forEach { mode ->
            val cmd = AppOpsController.buildRuleCommandsForTest(pkg, fineLoc, mode, isRuntimeGranted = true)
            assertFalse("Must never emit pm grant for $mode (granted)", cmd.contains("pm grant"))
            assertTrue("Expected --uid appops set for $mode", cmd.contains("cmd appops set --user 0 --uid $pkg FINE_LOCATION ${mode.wire}"))
            assertTrue("Expected pkg appops set for $mode", cmd.contains("cmd appops set --user 0 $pkg FINE_LOCATION ${mode.wire}"))
        }

        // DENY always denies AppOps and revokes runtime permission (without swallowing errors on single-app apply)
        val denyCmd = AppOpsController.buildRuleCommandsForTest(pkg, camera, PermMode.DENY, isRuntimeGranted = false)
        assertFalse(denyCmd.contains("pm grant"))
        assertTrue(denyCmd.contains("cmd appops set --user 0 --uid $pkg CAMERA deny"))
        assertTrue(denyCmd.endsWith("pm revoke --user 0 $pkg android.permission.CAMERA"))
        assertFalse(denyCmd.contains("pm revoke --user 0 $pkg android.permission.CAMERA 2>/dev/null || true"))

        val batchDenyCmd = AppOpsController.buildRuleCommandsForTest(pkg, camera, PermMode.DENY, isRuntimeGranted = false, swallowRevokeError = true)
        assertTrue(batchDenyCmd.contains("pm revoke --user 0 $pkg android.permission.CAMERA 2>/dev/null || true"))

        // DEFAULT restores granted runtime perm UID op to allow, leaves ungranted UID op untouched
        val defGranted = AppOpsController.buildRuleCommandsForTest(pkg, fineLoc, PermMode.DEFAULT, isRuntimeGranted = true)
        assertTrue(defGranted.contains("cmd appops set --user 0 --uid $pkg FINE_LOCATION allow"))
        assertTrue(defGranted.contains("cmd appops set --user 0 $pkg FINE_LOCATION default"))

        val defUngranted = AppOpsController.buildRuleCommandsForTest(pkg, fineLoc, PermMode.DEFAULT, isRuntimeGranted = false)
        assertFalse(defUngranted.contains("--uid"))
        assertTrue(defUngranted.contains("cmd appops set --user 0 $pkg FINE_LOCATION default"))

        // Non-runtime ops (e.g. READ_CLIPBOARD) still set both uid and pkg AppOps directly
        val clipCmd = AppOpsController.buildRuleCommandsForTest(pkg, clipboard, PermMode.IGNORE, isRuntimeGranted = false)
        assertFalse(clipCmd.contains("pm grant"))
        assertTrue(clipCmd.contains("cmd appops set --user 0 --uid $pkg READ_CLIPBOARD ignore"))
        assertTrue(clipCmd.contains("cmd appops set --user 0 $pkg READ_CLIPBOARD ignore"))
    }

    @Test
    fun motionSensors_catalogTemplatesAndSensorServiceCommands() {
        val motionSpec = PermCatalog.BY_OP["MOTION_SENSORS"]
        assertTrue("MOTION_SENSORS must exist in PermCatalog", motionSpec != null)
        assertEquals(2, motionSpec!!.riskWeight)

        val strictTpl = PermCatalog.BUILT_IN_TEMPLATES.first { it.id == "tpl_strict_isolation" }
        assertEquals(PermMode.IGNORE, strictTpl.rules["MOTION_SENSORS"])

        val antiShake = PermCatalog.BUILT_IN_TEMPLATES.first { it.id == "tpl_anti_shake" }
        assertEquals(PermMode.IGNORE, antiShake.rules["MOTION_SENSORS"])
        assertEquals(PermMode.IGNORE, antiShake.rules["GET_INSTALLED_APPS"])
        assertEquals(PermMode.FOREGROUND, antiShake.rules["READ_CLIPBOARD"])

        val pkg = "com.example.ads"
        // Default dual-engine mode: IGNORE / DENY -> sensorservice set-uid-state idle
        val ignoreCmd = AppOpsController.buildRuleCommandsForTest(pkg, motionSpec, PermMode.IGNORE, motionPrecisionOnly = false)
        val denyCmd = AppOpsController.buildRuleCommandsForTest(pkg, motionSpec, PermMode.DENY, motionPrecisionOnly = false)
        assertTrue(ignoreCmd.contains("cmd sensorservice set-uid-state $pkg idle"))
        assertTrue(denyCmd.contains("cmd sensorservice set-uid-state $pkg idle"))

        // Default dual-engine mode: ALLOW / DEFAULT / FOREGROUND -> reset-uid-state
        listOf(PermMode.ALLOW, PermMode.DEFAULT, PermMode.FOREGROUND).forEach { mode ->
            val cmd = AppOpsController.buildRuleCommandsForTest(pkg, motionSpec, mode, motionPrecisionOnly = false)
            assertTrue("Expected reset-uid-state for $mode", cmd.contains("cmd sensorservice reset-uid-state $pkg"))
        }

        // Precision-only mode: always reset-uid-state so Light/Proximity stay alive
        listOf(PermMode.IGNORE, PermMode.DENY, PermMode.ALLOW, PermMode.DEFAULT).forEach { mode ->
            val cmd = AppOpsController.buildRuleCommandsForTest(pkg, motionSpec, mode, motionPrecisionOnly = true)
            assertTrue("Expected reset-uid-state in precision-only mode for $mode", cmd.contains("cmd sensorservice reset-uid-state $pkg"))
            assertFalse(cmd.contains(" set-uid-state"))
        }
    }

    @Test
    fun appMotionSensorHook_blocksMotionTypesAndAllowsLightAndProximity() {
        // Blocked motion/gravity/gyro types
        assertTrue(AppMotionSensorHook.isMotionSensorType(1))  // TYPE_ACCELEROMETER
        assertTrue(AppMotionSensorHook.isMotionSensorType(3))  // TYPE_ORIENTATION
        assertTrue(AppMotionSensorHook.isMotionSensorType(4))  // TYPE_GYROSCOPE
        assertTrue(AppMotionSensorHook.isMotionSensorType(9))  // TYPE_GRAVITY
        assertTrue(AppMotionSensorHook.isMotionSensorType(10)) // TYPE_LINEAR_ACCELERATION
        assertTrue(AppMotionSensorHook.isMotionSensorType(11)) // TYPE_ROTATION_VECTOR
        assertTrue(AppMotionSensorHook.isMotionSensorType(15)) // TYPE_GAME_ROTATION_VECTOR
        assertTrue(AppMotionSensorHook.isMotionSensorType(16)) // TYPE_GYROSCOPE_UNCALIBRATED
        assertTrue(AppMotionSensorHook.isMotionSensorType(17)) // TYPE_SIGNIFICANT_MOTION
        assertTrue(AppMotionSensorHook.isMotionSensorType(20)) // TYPE_GEOMAGNETIC_ROTATION_VECTOR
        assertTrue(AppMotionSensorHook.isMotionSensorType(35)) // TYPE_ACCELEROMETER_UNCALIBRATED

        // Non-motion sensors must remain allowed
        assertFalse(AppMotionSensorHook.isMotionSensorType(5)) // TYPE_LIGHT
        assertFalse(AppMotionSensorHook.isMotionSensorType(8)) // TYPE_PROXIMITY
        assertFalse(AppMotionSensorHook.isMotionSensorType(6)) // TYPE_PRESSURE
        assertFalse(AppMotionSensorHook.isMotionSensorType(2)) // TYPE_MAGNETIC_FIELD

        // Per-caller hook config (replaces world-readable Settings.Global payload)
        SystemPolicyEngine.setSnapshotForTesting(
            SystemPolicyEngine.PolicySnapshot(
                updatedMs = 42L,
                appRules = mapOf(
                    "com.example.shop" to mapOf("MOTION_SENSORS" to PermMode.IGNORE),
                    "com.example.video" to mapOf("MOTION_SENSORS" to PermMode.DENY),
                    "com.example.chat" to mapOf("CAMERA" to PermMode.DENY)
                ),
                trackerRules = mapOf(
                    "com.example.shop" to SystemPolicyEngine.TrackerRule(
                        enabled = true,
                        blocked = setOf("umeng.com"),
                        allowed = setOf("push.umeng.com")
                    )
                )
            )
        )
        try {
            val shop = SystemPolicyEngine.hookConfFor("com.example.shop", 10123)
            assertEquals(PermMode.IGNORE, shop?.motionMode)
            assertEquals(true, shop?.trackerEnabled)
            assertEquals(setOf("umeng.com"), shop?.trackerBlocked)
            assertEquals(setOf("push.umeng.com"), shop?.trackerAllowed)
            assertEquals(42L, shop?.version)

            val video = SystemPolicyEngine.hookConfFor("com.example.video", 10124)
            assertEquals(PermMode.DENY, video?.motionMode)
            assertEquals(false, video?.trackerEnabled)

            // Apps without motion/tracker rules and protected callers get nothing (stock-identical null)
            assertNull(SystemPolicyEngine.hookConfFor("com.example.chat", 10125))
            assertNull(SystemPolicyEngine.hookConfFor("com.example.other", 10126))
            assertNull(SystemPolicyEngine.hookConfFor("com.example.shop", 1000))
        } finally {
            SystemPolicyEngine.resetForTesting()
        }
    }

    @Test
    fun policyStore_supportsInPlaceBuiltInTemplateOverridesAndRestore() {
        val baseConfig = PermConfig()
        val builtInId = "tpl_privacy_balanced"
        val factoryTpl = PolicyStore.findTemplate(baseConfig, builtInId)!!

        assertTrue(PolicyStore.isBuiltInTemplateId(builtInId))
        assertFalse(PolicyStore.isBuiltInTemplateId("custom_1"))
        assertFalse(PolicyStore.isBuiltInModified(baseConfig, builtInId))

        // Override built-in template in-place plus add an extra custom template
        val overrideTpl = PermTemplate(
            id = builtInId,
            name = "我的隐私收敛",
            description = "自定义调整后的内置模板",
            builtIn = false,
            rules = mapOf(
                "GET_INSTALLED_APPS" to PermMode.IGNORE,
                "MOTION_SENSORS" to PermMode.IGNORE
            )
        )
        val extraCustom = PermTemplate(
            id = "custom_1",
            name = "自建模板",
            description = "纯自定义",
            builtIn = true, // allTemplates should normalize non-built-in IDs to builtIn = false
            rules = mapOf("READ_CLIPBOARD" to PermMode.IGNORE)
        )
        val modifiedConfig = baseConfig.copy(customTemplates = listOf(overrideTpl, extraCustom))

        assertTrue(PolicyStore.isBuiltInModified(modifiedConfig, builtInId))
        assertFalse(PolicyStore.isBuiltInModified(modifiedConfig, "custom_1"))

        val merged = PolicyStore.allTemplates(modifiedConfig)
        assertEquals(PermCatalog.BUILT_IN_TEMPLATES.size + 1, merged.size)

        val mergedBuiltIn = merged.first { it.id == builtInId }
        assertTrue("Overridden built-in must remain builtIn=true", mergedBuiltIn.builtIn)
        assertEquals("我的隐私收敛", mergedBuiltIn.name)
        assertEquals(PermMode.IGNORE, mergedBuiltIn.rules["MOTION_SENSORS"])

        val mergedCustom = merged.first { it.id == "custom_1" }
        assertFalse("Extra custom template must be builtIn=false", mergedCustom.builtIn)

        // Removing the override restores factory defaults cleanly
        val restoredConfig = modifiedConfig.copy(
            customTemplates = modifiedConfig.customTemplates.filterNot { it.id == builtInId }
        )
        assertFalse(PolicyStore.isBuiltInModified(restoredConfig, builtInId))
        val restored = PolicyStore.findTemplate(restoredConfig, builtInId)!!
        assertEquals(factoryTpl, restored)
    }

    @Test
    fun geoCoordConverter_wgs84Gcj02AndMercatorRoundTrip() {
        // Beijing (inside mainland China): GCJ-02 shifts from WGS-84 and inverse recovers within < 0.0001 deg
        val bjLat = 39.9042
        val bjLng = 116.4074
        assertFalse(GeoCoordConverter.isOutOfChina(bjLat, bjLng))

        val gcj = GeoCoordConverter.wgs84ToGcj02(bjLat, bjLng)
        assertTrue("GCJ-02 in Beijing must differ from WGS-84", kotlin.math.abs(gcj.lng - bjLng) > 0.001)
        val back = GeoCoordConverter.gcj02ToWgs84(gcj.lat, gcj.lng)
        assertEquals(bjLat, back.lat, 0.00001)
        assertEquals(bjLng, back.lng, 0.00001)

        // Tokyo (outside mainland China): pass-through unchanged
        val tokyoLat = 35.6762
        val tokyoLng = 139.6503
        assertTrue(GeoCoordConverter.isOutOfChina(tokyoLat, tokyoLng))
        val tokyoGcj = GeoCoordConverter.wgs84ToGcj02(tokyoLat, tokyoLng)
        assertEquals(tokyoLat, tokyoGcj.lat, 1e-9)
        assertEquals(tokyoLng, tokyoGcj.lng, 1e-9)
        val tokyoBack = GeoCoordConverter.gcj02ToWgs84(tokyoLat, tokyoLng)
        assertEquals(tokyoLat, tokyoBack.lat, 1e-9)
        assertEquals(tokyoLng, tokyoBack.lng, 1e-9)

        // Web Mercator round-trip at zoom 12 and zoom 16
        listOf(12, 16).forEach { zoom ->
            val (px, py) = GeoCoordConverter.latLngToWorldPixel(bjLat, bjLng, zoom)
            val rt = GeoCoordConverter.worldPixelToLatLng(px, py, zoom)
            assertEquals(bjLat, rt.lat, 1e-5)
            assertEquals(bjLng, rt.lng, 1e-5)
        }

        // Longitude wrap & latitude clamp
        val wrapped = GeoCoordConverter.worldPixelToLatLng(-10.0, -50.0, 10)
        assertTrue(wrapped.lng in -180.0..<180.0)
        assertEquals(85.0511, wrapped.lat, 1e-4)

        // Tile URLs
        assertTrue(MapTileSource.AMAP.tileUrl(14, 13490, 6210).contains("scale=2"))
        assertEquals("https://tile.openstreetmap.org/14/13490/6210.png", MapTileSource.OSM.tileUrl(14, 13490, 6210))
    }

    @Test
    fun essentialVisiblePackages_preservesGmsAndPlayStoreWhileHidingThirdParty() {
        assertTrue(SystemPolicyEngine.isEssentialVisiblePackage("com.google.android.gms"))
        assertTrue(SystemPolicyEngine.isEssentialVisiblePackage("com.android.vending"))
        assertTrue(SystemPolicyEngine.isEssentialVisiblePackage("com.google.android.gsf"))
        assertTrue(SystemPolicyEngine.isEssentialVisiblePackage("com.google.android.trichromelibrary"))
        assertTrue(SystemPolicyEngine.isEssentialVisiblePackage("com.google.android.providers.media.module"))
        assertTrue(SystemPolicyEngine.isEssentialVisiblePackage("com.android.packageinstaller"))

        assertFalse(SystemPolicyEngine.isEssentialVisiblePackage("com.tencent.mm"))
        assertFalse(SystemPolicyEngine.isEssentialVisiblePackage("com.taobao.taobao"))
        assertFalse(SystemPolicyEngine.isEssentialVisiblePackage("com.permguard.app"))
    }

    @Test
    fun frameworkExcludedFromBulk_protectsGmsAndCoreWithoutExcludingUserApps() {
        assertTrue(PermCatalog.isFrameworkExcludedFromBulk("com.google.android.gms"))
        assertTrue(PermCatalog.isFrameworkExcludedFromBulk("com.android.vending"))
        assertTrue(PermCatalog.isFrameworkExcludedFromBulk("com.google.android.gsf"))
        assertTrue(PermCatalog.isFrameworkExcludedFromBulk("com.google.android.trichromelibrary_647800033"))
        assertTrue(PermCatalog.isFrameworkExcludedFromBulk("com.google.android.ext.services"))
        assertTrue(PermCatalog.isFrameworkExcludedFromBulk("com.google.android.providers.media.module"))
        assertTrue(PermCatalog.isFrameworkExcludedFromBulk("com.android.providers.contacts"))
        assertTrue(PermCatalog.isFrameworkExcludedFromBulk("com.permguard.app"))
        assertTrue(PermCatalog.isFrameworkExcludedFromBulk("android"))

        assertFalse(PermCatalog.isFrameworkExcludedFromBulk("com.tencent.mm"))
        assertFalse(PermCatalog.isFrameworkExcludedFromBulk("com.taobao.taobao"))
        assertFalse(PermCatalog.isFrameworkExcludedFromBulk("com.android.chrome"))
        assertFalse(PermCatalog.isFrameworkExcludedFromBulk("com.google.android.apps.maps"))
    }

    @Test
    fun firewallController_syncCommandsAndWifiMobileRoundTrip() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val cfg = PermConfig(
            blockedWifiPackages = setOf("com.example.wifi", "com.example.both"),
            blockedMobilePackages = setOf("com.example.mobile", "com.example.both")
        )
        val encoded = json.encodeToString(PermConfig.serializer(), cfg)
        val decoded = json.decodeFromString<PermConfig>(encoded)
        assertTrue(decoded.isWifiBlocked("com.example.wifi"))
        assertFalse(decoded.isMobileBlocked("com.example.wifi"))
        assertTrue(decoded.isMobileBlocked("com.example.mobile"))
        assertTrue(decoded.isWifiBlocked("com.example.both") && decoded.isMobileBlocked("com.example.both"))

        val rules = mapOf(
            0 to NetworkBlockRule(blockWifi = true, blockMobile = true),
            1000 to NetworkBlockRule(blockWifi = true, blockMobile = true),
            9999 to NetworkBlockRule(blockWifi = true, blockMobile = false),
            10110 to NetworkBlockRule(blockWifi = true, blockMobile = false),
            10120 to NetworkBlockRule(blockWifi = false, blockMobile = true),
            10130 to NetworkBlockRule(blockWifi = true, blockMobile = true)
        )
        val script = FirewallController.buildFirewallSyncCommandsForTest(rules)
        assertTrue(script.contains("for bin in iptables ip6tables; do"))
        assertTrue(script.contains("-w -N PERMGUARD_FW"))
        assertTrue(script.contains("-w -C OUTPUT -j PERMGUARD_FW"))
        assertTrue(script.contains("-w -F PERMGUARD_FW"))

        // Wi-Fi only (10110)
        assertTrue(script.contains("-w -A PERMGUARD_FW -o wlan+ -m owner --uid-owner 10110 -j REJECT"))
        assertFalse(script.contains("-o rmnet+ -m owner --uid-owner 10110"))

        // Mobile only (10120)
        assertTrue(script.contains("-w -A PERMGUARD_FW -o rmnet+ -m owner --uid-owner 10120 -j REJECT"))
        assertTrue(script.contains("-w -A PERMGUARD_FW -o ccmni+ -m owner --uid-owner 10120 -j REJECT"))
        assertTrue(script.contains("-w -A PERMGUARD_FW -o r_rmnet+ -m owner --uid-owner 10120 -j REJECT"))
        assertFalse(script.contains("-o wlan+ -m owner --uid-owner 10120"))

        // Both blocked (10130) -> unfiltered REJECT
        assertTrue(script.contains("-w -A PERMGUARD_FW -m owner --uid-owner 10130 -j REJECT"))

        // Core system UIDs never blocked
        assertFalse("Must never block UID 0", script.contains("--uid-owner 0 "))
        assertFalse("Must never block UID 1000", script.contains("--uid-owner 1000 "))
        assertFalse("Must never block UID 9999", script.contains("--uid-owner 9999 "))
    }

    @Test
    fun placeNameResolver_formatsCleanDeduplicatedChineseAddresses() {
        // Municipality deduplication ("北京市" + "北京市" -> "北京市") and duplicate road/feature removal
        val beijing = PlaceNameResolver.formatPlaceNames(
            admin = "北京市",
            city = "北京市",
            district = "东城区",
            road = "东长安街",
            feature = "东长安街"
        )
        assertEquals("北京市东城区", beijing.shortName)
        assertEquals("北京市东城区东长安街", beijing.fullAddress)

        // Province + City + District + Road + Landmark
        val dalian = PlaceNameResolver.formatPlaceNames(
            admin = "辽宁省",
            city = "大连市",
            district = "沙河口区",
            road = "中山路",
            feature = "星海广场"
        )
        assertEquals("大连市沙河口区", dalian.shortName)
        assertEquals("大连市沙河口区中山路 · 星海广场", dalian.fullAddress)

        // Plus code and house number filtering
        val shanghai = PlaceNameResolver.formatPlaceNames(
            admin = "上海市",
            city = "上海市",
            district = "浦东新区",
            road = "世纪大道",
            feature = "W234+56"
        )
        assertEquals("上海市浦东新区", shanghai.shortName)
        assertEquals("上海市浦东新区世纪大道", shanghai.fullAddress)

        val houseNumFiltered = PlaceNameResolver.formatPlaceNames(
            admin = "北京市",
            city = "北京市",
            district = "海淀区",
            road = "中关村大街",
            feature = "18号"
        )
        assertEquals("北京市海淀区", houseNumFiltered.shortName)
        assertEquals("北京市海淀区中关村大街", houseNumFiltered.fullAddress)

        // Overseas Chinese naming
        val tokyo = PlaceNameResolver.formatPlaceNames(
            admin = "东京都",
            city = "东京",
            district = "涩谷区",
            road = "道玄坂",
            feature = null
        )
        assertEquals("东京涩谷区", tokyo.shortName)
        assertEquals("东京涩谷区道玄坂", tokyo.fullAddress)

        // Blank / Plus-code-only input produces empty PlaceInfo
        val empty = PlaceNameResolver.formatPlaceNames(null, " ", "8P4F+7R", null, "12345")
        assertEquals("", empty.shortName)
        assertEquals("", empty.fullAddress)
    }

    @Test
    fun placeNameResolver_parsesNominatimSearchResults() {
        val sampleJson = """
            [
              {
                "lat": "39.914102",
                "lon": "116.410912",
                "name": "王府井大街",
                "display_name": "王府井大街, 东华门街道, 东城区, 北京市, 100006, 中国",
                "address": {
                  "road": "王府井大街",
                  "city_district": "东城区",
                  "city": "北京市",
                  "state": "北京市",
                  "country": "中国"
                }
              },
              {
                "lat": "31.239702",
                "lon": "121.499763",
                "name": "东方明珠",
                "display_name": "东方明珠, 世纪大道, 陆家嘴街道, 浦东新区, 上海市, 200120, 中国",
                "address": {
                  "tourism": "东方明珠",
                  "road": "世纪大道",
                  "suburb": "浦东新区",
                  "city": "上海市",
                  "state": "上海市",
                  "country": "中国"
                }
              },
              {
                "lat": "bad_lat",
                "lon": "121.5",
                "name": "无效条目"
              }
            ]
        """.trimIndent()

        val results = PlaceNameResolver.parseNominatimSearchJson(sampleJson)
        assertEquals(2, results.size)

        assertEquals("王府井大街", results[0].name)
        assertEquals("北京市东城区", results[0].subtitle)
        assertEquals(39.914102, results[0].lat, 1e-6)
        assertEquals(116.410912, results[0].lng, 1e-6)

        assertEquals("东方明珠", results[1].name)
        assertEquals("上海市浦东新区", results[1].subtitle)
        assertEquals(31.239702, results[1].lat, 1e-6)
        assertEquals(121.499763, results[1].lng, 1e-6)

        // Malformed or empty JSON safely returns empty list
        assertTrue(PlaceNameResolver.parseNominatimSearchJson("not-json").isEmpty())
        assertTrue(PlaceNameResolver.parseNominatimSearchJson("[]").isEmpty())
    }

    @Test
    fun privilegeModeAndCapabilitySnapshot_matrixMatchesRootShizukuAndBasic() {
        assertEquals(PrivilegeMode.AUTO, PrivilegeMode.fromWire("auto"))
        assertEquals(PrivilegeMode.ROOT, PrivilegeMode.fromWire("ROOT"))
        assertEquals(PrivilegeMode.SHIZUKU, PrivilegeMode.fromWire("shizuku"))
        assertEquals(PrivilegeMode.BASIC, PrivilegeMode.fromWire("basic"))
        assertEquals(PrivilegeMode.AUTO, PrivilegeMode.fromWire("unknown"))

        // Backend resolution rules
        assertEquals(ActiveBackend.ROOT, PrivilegedShell.resolveBackendFromFlags(PrivilegeMode.AUTO, rootAvailable = true, shizukuAuthorized = true))
        assertEquals(ActiveBackend.SHIZUKU, PrivilegedShell.resolveBackendFromFlags(PrivilegeMode.AUTO, rootAvailable = false, shizukuAuthorized = true))
        assertEquals(ActiveBackend.NONE, PrivilegedShell.resolveBackendFromFlags(PrivilegeMode.AUTO, rootAvailable = false, shizukuAuthorized = false))
        assertEquals(ActiveBackend.SHIZUKU, PrivilegedShell.resolveBackendFromFlags(PrivilegeMode.SHIZUKU, rootAvailable = true, shizukuAuthorized = true))
        assertEquals(ActiveBackend.NONE, PrivilegedShell.resolveBackendFromFlags(PrivilegeMode.ROOT, rootAvailable = false, shizukuAuthorized = true))
        assertEquals(ActiveBackend.NONE, PrivilegedShell.resolveBackendFromFlags(PrivilegeMode.BASIC, rootAvailable = true, shizukuAuthorized = true))

        // Full Root + LSPosed Hook capabilities
        val rootHook = CapabilitySnapshot(ActiveBackend.ROOT, hookActive = true, rootAvailable = true, shizukuRunning = false, shizukuAuthorized = false)
        assertTrue(rootHook.canManageAppOps && rootHook.canFreezeApps && rootHook.canMuteMotionSensors && rootHook.canReadDeviceLocation)
        assertTrue(rootHook.canUseFirewall && rootHook.canUseSystemHooks && rootHook.canUseFakeLocation && rootHook.canSpoofAndroidId)

        // Root without LSPosed hook
        val rootOnly = CapabilitySnapshot(ActiveBackend.ROOT, hookActive = false, rootAvailable = true, shizukuRunning = false, shizukuAuthorized = false)
        assertTrue(rootOnly.canManageAppOps && rootOnly.canFreezeApps && rootOnly.canUseFirewall)
        assertFalse(rootOnly.canUseSystemHooks || rootOnly.canUseFakeLocation || rootOnly.canSpoofAndroidId)

        // Shizuku No-Root capabilities
        val shizuku = CapabilitySnapshot(ActiveBackend.SHIZUKU, hookActive = false, rootAvailable = false, shizukuRunning = true, shizukuAuthorized = true)
        assertTrue(shizuku.canManageAppOps && shizuku.canFreezeApps && shizuku.canMuteMotionSensors && shizuku.canReadDeviceLocation)
        assertFalse(shizuku.canUseFirewall || shizuku.canUseSystemHooks || shizuku.canUseFakeLocation || shizuku.canSpoofAndroidId)

        // Basic Read-Only capabilities
        val basic = CapabilitySnapshot(ActiveBackend.NONE, hookActive = false, rootAvailable = false, shizukuRunning = false, shizukuAuthorized = false)
        assertFalse(basic.canManageAppOps || basic.canFreezeApps || basic.canMuteMotionSensors || basic.canReadDeviceLocation || basic.canUseFirewall)
    }

    @Test
    fun undoHistoryStore_roundTripsConfigSnapshots() {
        val original = PermConfig(
            privilegeMode = "shizuku",
            fakeLocationEnabled = true,
            fakeLocationName = "北京市东城区",
            appRules = mapOf("com.example.shop" to mapOf("READ_CLIPBOARD" to PermMode.IGNORE)),
            blockedWifiPackages = setOf("com.example.shop")
        )
        val entry = UndoHistoryStore.createEntry(
            summary = "修改剪贴板权限",
            pkg = "com.example.shop",
            previousConfig = original,
            ts = 1_700_000_000_000L
        )
        val encodedList = UndoHistoryStore.encodeEntries(listOf(entry))
        val decodedList = UndoHistoryStore.decodeEntries(encodedList)
        assertEquals(1, decodedList.size)
        assertEquals("修改剪贴板权限", decodedList[0].summary)
        assertEquals("com.example.shop", decodedList[0].pkg)

        val restored = UndoHistoryStore.decodeRules(decodedList[0])
        assertNotNull(restored)
        assertEquals(original, restored)
    }

    @Test
    fun activityStatsStore_aggregatesIdempotentlyAndPrunesOldDays() {
        val zone = ZoneOffset.UTC
        val today = LocalDate.of(2026, 5, 10)
        val todayTs = today.atTime(12, 0).toInstant(zone).toEpochMilli()
        val yesterdayTs = today.minusDays(1).atTime(9, 30).toInstant(zone).toEpochMilli()
        val expiredTs = today.minusDays(35).atTime(8, 0).toInstant(zone).toEpochMilli()

        val events = listOf(
            PermEvent(ts = todayTs, pkg = "com.example.a", op = "READ_CLIPBOARD", action = "FG_BLOCK", isBackground = true, count = 4),
            PermEvent(ts = todayTs + 1000, pkg = "com.example.a", op = "FINE_LOCATION", action = "ALLOW", isBackground = false, count = 2),
            PermEvent(ts = yesterdayTs, pkg = "com.example.b", op = "GET_INSTALLED_APPS", action = "IGNORE", isBackground = false, count = 3),
            PermEvent(ts = expiredTs, pkg = "com.example.old", op = "CAMERA", action = "DENY", isBackground = true, count = 5)
        )

        val state1 = ActivityStatsStore.ingestIntoState(ActivityStatsStore.StatsState(), events, nowDate = today, zoneId = zone)
        // Re-ingesting the same batch must be 100% idempotent
        val state2 = ActivityStatsStore.ingestIntoState(state1, events, nowDate = today, zoneId = zone)
        assertEquals(state1, state2)

        val stats7d = ActivityStatsStore.computePeriodStats(state2, days = 7, nowDate = today)
        assertEquals(7, stats7d.dailySeries.size)
        assertEquals(9, stats7d.total)     // 4 + 2 + 3 (expired 5 pruned)
        assertEquals(7, stats7d.blocked)   // 4 + 3
        assertEquals(4, stats7d.bgBlocked) // 4
        assertEquals("com.example.a" to 6, stats7d.topApps.first())
        assertEquals("com.example.b" to 3, stats7d.topApps[1])
        assertEquals("READ_CLIPBOARD" to 4, stats7d.topOps.first())
        assertFalse(state2.daily.keys.any { it.startsWith("2026-04-05") })
    }

    @Test
    fun permEventDefaults_andAppManagerControllerGuards() {
        val legacyEventJson = """{"ts":1700000000000,"pkg":"com.example.app","op":"READ_CLIPBOARD","action":"IGNORE"}"""
        val ev = Json { ignoreUnknownKeys = true }.decodeFromString<PermEvent>(legacyEventJson)
        assertFalse(ev.isBackground)
        assertEquals(1, ev.count)
        assertTrue(ev.isBlocked)

        // AppManagerController must protect PermGuard itself and core system packages
        assertTrue(AppManagerController.isProtectedTarget("com.permguard.app"))
        assertTrue(AppManagerController.isProtectedTarget("android"))
        assertTrue(AppManagerController.isProtectedTarget("com.android.systemui"))
        assertTrue(AppManagerController.isProtectedTarget(""))
        assertNull(AppManagerController.buildFreezeCommand("com.permguard.app"))
        assertNull(AppManagerController.buildForceStopCommand("com.permguard.app"))
        assertNull(AppManagerController.buildFreezeCommand("android"))

        assertFalse(AppManagerController.isProtectedTarget("com.example.bloat"))
        assertEquals("pm disable-user --user 0 com.example.bloat", AppManagerController.buildFreezeCommand("com.example.bloat"))
        assertEquals("pm enable --user 0 com.example.bloat", AppManagerController.buildUnfreezeCommand("com.example.bloat"))
        assertEquals("am force-stop com.example.bloat", AppManagerController.buildForceStopCommand("com.example.bloat"))
    }

    @Test
    fun activityStatsV2_hourlyDailyFgBgAttentionAndRoutineSeparation() {
        val zone = ZoneOffset.UTC
        val nowDt = LocalDateTime.of(2026, 5, 10, 14, 30)
        val tsAt = { h: Int, m: Int ->
            LocalDateTime.of(2026, 5, 10, h, m).toInstant(zone).toEpochMilli()
        }
        val yesterdayTs = LocalDateTime.of(2026, 5, 9, 11, 0).toInstant(zone).toEpochMilli()

        // Verify Jiumi 10/20/60 threshold mapping
        assertEquals(10, ActivityStatsStore.attentionThresholdForOp("READ_CLIPBOARD"))
        assertEquals(10, ActivityStatsStore.attentionThresholdForOp("ANDROID_ID"))
        assertEquals(20, ActivityStatsStore.attentionThresholdForOp("GET_INSTALLED_APPS"))
        assertEquals(20, ActivityStatsStore.attentionThresholdForOp("READ_CONTACTS"))
        assertEquals(60, ActivityStatsStore.attentionThresholdForOp("FINE_LOCATION"))

        // Verify routine system vs user app classification
        assertTrue(ActivityStatsStore.isRoutineSystemPackage("com.google.android.gms"))
        assertTrue(ActivityStatsStore.isRoutineSystemPackage("com.google.android.as"))
        assertTrue(ActivityStatsStore.isRoutineSystemPackage("com.miui.securitycenter"))
        assertFalse(ActivityStatsStore.isRoutineSystemPackage("com.android.chrome"))
        assertFalse(ActivityStatsStore.isRoutineSystemPackage("com.example.shop"))

        val events = listOf(
            // User app A: 12 blocked clipboard reads in last hour -> triggers FREQUENT_DENIED (>=10) + BACKGROUND_ACCESS
            PermEvent(ts = tsAt(14, 5), pkg = "com.example.shop", op = "READ_CLIPBOARD", action = "FG_BLOCK", isBackground = true, count = 12),
            // User app A: 3 foreground location accesses at 09:00
            PermEvent(ts = tsAt(9, 15), pkg = "com.example.shop", op = "FINE_LOCATION", action = "ALLOW", isBackground = false, count = 3),
            // User app B: 22 allowed app-list queries in last hour -> triggers FREQUENT_ACCESS (>=20)
            PermEvent(ts = tsAt(14, 20), pkg = "com.example.social", op = "GET_INSTALLED_APPS", action = "ALLOW", isBackground = false, count = 22),
            // Routine system app GMS: 80 background location calls -> placed into routineSystemApps, NOT attentionFindings
            PermEvent(ts = tsAt(14, 10), pkg = "com.google.android.gms", op = "FINE_LOCATION", action = "ALLOW", isBackground = true, count = 80),
            // Yesterday event for 7d verification
            PermEvent(ts = yesterdayTs, pkg = "com.example.shop", op = "CAMERA", action = "IGNORE", isBackground = false, count = 5)
        )

        val v2 = ActivityStatsStore.ingestIntoV2State(ActivityStatsStore.StatsV2State(), events, nowDateTime = nowDt, zoneId = zone)
        // Idempotent re-ingestion must not double-count
        val v2Again = ActivityStatsStore.ingestIntoV2State(v2, events, nowDateTime = nowDt, zoneId = zone)
        assertEquals(v2, v2Again)

        val global24h = ActivityStatsStore.computeGlobalAnalytics(v2, StatsRange.TODAY_24H, events, nowDateTime = nowDt, zoneId = zone)
        assertEquals(24, global24h.trend.size)
        assertEquals("00", global24h.trend.first().label)
        assertEquals("23", global24h.trend.last().label)
        assertEquals(117, global24h.total)      // 12 + 3 + 22 + 80 (yesterday excluded)
        assertEquals(25, global24h.fgTotal)     // 3 + 22
        assertEquals(92, global24h.bgTotal)     // 12 + 80
        assertEquals(12, global24h.blockedTotal)
        assertEquals(114, global24h.peakBucket) // hour 14: 12 + 22 + 80

        // User apps vs Routine system separation
        assertEquals(listOf("com.example.social", "com.example.shop"), global24h.topUserApps.map { it.pkg })
        assertEquals(listOf("com.google.android.gms"), global24h.routineSystemApps.map { it.pkg })

        // Attention findings: FREQUENT_DENIED (shop/clipboard), FREQUENT_ACCESS (social/applist), BACKGROUND_ACCESS (shop)
        assertTrue(global24h.attentionFindings.any { it.pkg == "com.example.shop" && it.kind == AttentionKind.FREQUENT_DENIED && it.count == 12 })
        assertTrue(global24h.attentionFindings.any { it.pkg == "com.example.social" && it.kind == AttentionKind.FREQUENT_ACCESS && it.count == 22 })
        assertTrue(global24h.attentionFindings.any { it.pkg == "com.example.shop" && it.kind == AttentionKind.BACKGROUND_ACCESS && it.count == 12 })
        assertFalse("Routine system GMS must not clutter global attention findings", global24h.attentionFindings.any { it.pkg == "com.google.android.gms" })

        // Single-app 7-day analytics & category breakdown for com.example.shop
        val app7d = ActivityStatsStore.computeAppAnalytics(v2, "com.example.shop", StatsRange.DAYS_7, events, nowDateTime = nowDt, zoneId = zone)
        assertEquals(7, app7d.trend.size)
        assertEquals(20, app7d.total)          // 12 + 3 + 5
        assertEquals(8, app7d.fgTotal)         // 3 + 5
        assertEquals(12, app7d.bgTotal)        // 12
        assertEquals(17, app7d.blockedTotal)   // 12 + 5
        assertEquals(12, app7d.bgBlockedTotal) // 12
        assertEquals(PermCategory.PRIVACY, app7d.categoryBreakdown.first().category)
        assertEquals(12, app7d.categoryBreakdown.first().total)
        assertTrue(app7d.categoryBreakdown.any { it.category == PermCategory.MEDIA_STORAGE && it.total == 5 })
        assertTrue(app7d.categoryBreakdown.any { it.category == PermCategory.LOCATION_SENSOR && it.total == 3 })
    }

    @Test
    fun customAndroidId_validationRandomDefaultAndPrecedence() {
        // Validation rules: exact 16 hex chars
        assertTrue(SystemPolicyEngine.isValidAndroidId("0123456789abcdef"))
        assertTrue(SystemPolicyEngine.isValidAndroidId("0123456789ABCDEF"))
        assertFalse(SystemPolicyEngine.isValidAndroidId("0123456789abcde"))   // 15 chars
        assertFalse(SystemPolicyEngine.isValidAndroidId("0123456789abcdef0")) // 17 chars
        assertFalse(SystemPolicyEngine.isValidAndroidId("0123456789abcdeg"))  // non-hex
        assertFalse(SystemPolicyEngine.isValidAndroidId(""))

        // Random ID generation format & uniqueness
        val r1 = SystemPolicyEngine.randomAndroidId()
        val r2 = SystemPolicyEngine.randomAndroidId()
        assertTrue(SystemPolicyEngine.isValidAndroidId(r1))
        assertTrue(SystemPolicyEngine.isValidAndroidId(r2))
        assertEquals(r1.lowercase(), r1)
        assertNotEquals(r1, r2)

        // Default deterministic ID
        val pkg = "com.example.shop"
        val def1 = SystemPolicyEngine.defaultFakeAndroidId(pkg)
        val def2 = SystemPolicyEngine.defaultFakeAndroidId(pkg)
        assertEquals(def1, def2)
        assertTrue(SystemPolicyEngine.isValidAndroidId(def1))

        // Custom override takes precedence (normalized lowercase), invalid override falls back to default
        SystemPolicyEngine.setSnapshotForTesting(
            SystemPolicyEngine.PolicySnapshot(
                spoofAndroidIdPackages = setOf(pkg, "com.example.bad"),
                customAndroidIds = mapOf(
                    pkg to "A1B2C3D4E5F60718",
                    "com.example.bad" to "not-valid-hex"
                )
            )
        )
        assertEquals("a1b2c3d4e5f60718", SystemPolicyEngine.generateFakeAndroidId(pkg))
        assertEquals(SystemPolicyEngine.defaultFakeAndroidId("com.example.bad"), SystemPolicyEngine.generateFakeAndroidId("com.example.bad"))

        // PermConfig serialization round-trip preserves customAndroidIds
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val cfg = PermConfig(
            spoofAndroidIdPackages = setOf(pkg),
            customAndroidIds = mapOf(pkg to "a1b2c3d4e5f60718")
        )
        val encoded = json.encodeToString(PermConfig.serializer(), cfg)
        val decoded = json.decodeFromString<PermConfig>(encoded)
        assertEquals("a1b2c3d4e5f60718", decoded.customAndroidIds[pkg])
    }

    @Test
    fun activityStatsV2_respectsCustomRetentionDaysPruning() {
        val zone = ZoneOffset.UTC
        val nowDt = LocalDateTime.of(2026, 5, 20, 12, 0)
        val tsDaysAgo = { d: Long ->
            nowDt.minusDays(d).toInstant(zone).toEpochMilli()
        }

        val events = listOf(
            PermEvent(ts = tsDaysAgo(0), pkg = "com.example.a", op = "READ_CLIPBOARD", action = "IGNORE", count = 2),
            PermEvent(ts = tsDaysAgo(6), pkg = "com.example.a", op = "READ_CLIPBOARD", action = "IGNORE", count = 3),
            PermEvent(ts = tsDaysAgo(10), pkg = "com.example.a", op = "READ_CLIPBOARD", action = "IGNORE", count = 4),
            PermEvent(ts = tsDaysAgo(20), pkg = "com.example.a", op = "READ_CLIPBOARD", action = "IGNORE", count = 5)
        )

        val state30 = ActivityStatsStore.ingestIntoV2State(
            ActivityStatsStore.StatsV2State(),
            events,
            nowDateTime = nowDt,
            zoneId = zone,
            retentionDays = 30
        )
        assertEquals(4, state30.daily.size)

        // Tightening retention to 14 days prunes 20-day-old bucket even with empty new events
        val state14 = ActivityStatsStore.ingestIntoV2State(
            state30,
            emptyList(),
            nowDateTime = nowDt,
            zoneId = zone,
            retentionDays = 14
        )
        assertEquals(3, state14.daily.size)
        assertFalse(state14.daily.containsKey("2026-04-30"))

        // Tightening retention to 7 days keeps only day 0 and day 6 (7 days inclusive)
        val state7 = ActivityStatsStore.ingestIntoV2State(
            state14,
            emptyList(),
            nowDateTime = nowDt,
            zoneId = zone,
            retentionDays = 7
        )
        assertEquals(2, state7.daily.size)
        assertTrue(state7.daily.containsKey("2026-05-20"))
        assertTrue(state7.daily.containsKey("2026-05-14"))
        assertFalse(state7.daily.containsKey("2026-05-10"))

        // Values below 7 clamp safely to 7
        val stateClamped = ActivityStatsStore.ingestIntoV2State(
            state7,
            emptyList(),
            nowDateTime = nowDt,
            zoneId = zone,
            retentionDays = 1
        )
        assertEquals(2, stateClamped.daily.size)
    }

    @Test
    fun updateChecker_semverComparisonAndReleaseParsing() {
        assertTrue(UpdateChecker.isNewerVersion("v1.0.1", "1.0.0"))
        assertTrue(UpdateChecker.isNewerVersion("1.2.0", "1.1.9"))
        assertTrue(UpdateChecker.isNewerVersion("v2.0", "1.9.9"))
        assertTrue(UpdateChecker.isNewerVersion("v1.1.0", "1.1.0-beta.1"))
        assertFalse(UpdateChecker.isNewerVersion("v1.0.0", "1.0.0"))
        assertFalse(UpdateChecker.isNewerVersion("v1.0.0-beta.1", "1.0.0"))
        assertFalse(UpdateChecker.isNewerVersion("v0.9.9", "1.0.0"))
        assertFalse(UpdateChecker.isNewerVersion("invalid", "1.0.0"))

        val sampleJson = """
            {
              "tag_name": "v1.2.0",
              "name": "PermGuard v1.2.0",
              "body": "- 修复问题\n- 优化性能",
              "html_url": "https://github.com/Felix-Jung/PermGuard/releases/tag/v1.2.0",
              "assets": [
                {
                  "name": "checksums.txt",
                  "browser_download_url": "https://example.com/checksums.txt",
                  "size": 128
                },
                {
                  "name": "PermGuard-v1.2.0.apk",
                  "browser_download_url": "https://example.com/PermGuard-v1.2.0.apk",
                  "size": 3670016
                }
              ]
            }
        """.trimIndent()
        val parsed = UpdateChecker.parseLatestReleaseJson(sampleJson).getOrThrow()
        assertEquals("v1.2.0", parsed.tagName)
        assertEquals("PermGuard-v1.2.0.apk", parsed.apkFileName)
        assertEquals("https://example.com/PermGuard-v1.2.0.apk", parsed.apkDownloadUrl)
        assertEquals(3670016L, parsed.apkSizeBytes)
        assertEquals("3.50 MB", UpdateChecker.formatFileSize(parsed.apkSizeBytes))
    }

    @Test
    fun noirEngine_andTrackerRuleMatcher_workEndToEnd() {
        assertEquals(DomainClass.TRACKER, Domains.classify("alog.umeng.com"))
        assertEquals(DomainClass.TRACKER, Domains.classify("api.ad.xiaomi.com"))
        assertEquals(DomainClass.FUNCTIONAL, Domains.classify("xmpush.xiaomi.com"))
        assertEquals(DomainClass.REVIEW, Domains.classify("api.example.cn"))

        val cleaned = Urls.sanitize(
            listOf(
                "https://schemas.android.com/apk/res/android",
                "http://localhost:8080/test",
                "http://192.168.1.1/api",
                "https://alog.umeng.com/app_logs",
                "https://alog.umeng.com/app_logs"
            )
        )
        assertEquals(listOf("https://alog.umeng.com/app_logs"), cleaned)

        val breakdown = Rules.breakdown(
            listOf("ACCESS_FINE_LOCATION", "QUERY_ALL_PACKAGES", "READ_PRIVILEGED_PHONE_STATE"),
            listOf("https://alog.umeng.com/app_logs", "wss://cmd.example.com/ws"),
            isSystem = true,
            debuggable = false
        )
        assertEquals(15, breakdown.values.sum())

        val blocked = setOf("umeng.com", "api.example.com/track")
        val allowed = setOf("push.umeng.com")
        assertEquals("umeng.com", NetworkRuleMatcher.findBlockingRule("alog.umeng.com", "/v1", blocked, allowed))
        assertNull(NetworkRuleMatcher.findBlockingRule("push.umeng.com", "/connect", blocked, allowed))
        assertEquals(
            "api.example.com/track",
            NetworkRuleMatcher.findBlockingRule("api.example.com", "/track/v2", blocked, allowed)
        )
        assertNull(NetworkRuleMatcher.findBlockingRule("api.example.com", "/login", blocked, allowed))
        assertTrue(NetworkRuleMatcher.isTrackableHostname("alog.umeng.com"))
        assertFalse(NetworkRuleMatcher.isTrackableHostname("192.168.1.5"))
    }

    @Test
    fun xposedScopeController_parsesJsonTableAndBuildsSafeCommand() {
        val json = """
            {
              "data": [
                {"APP_PACKAGE": "system", "USER_ID": 0},
                {"APP_PACKAGE": "com.tencent.mm", "USER_ID": 0},
                {"APP_PACKAGE": "com.openai.chatgpt", "USER_ID": 0}
              ],
              "success": true
            }
        """.trimIndent()
        val parsedJson = XposedScopeController.parseScopeJson(json)
        assertEquals(setOf("com.tencent.mm", "com.openai.chatgpt"), parsedJson)

        val table = """
            APP_PACKAGE       USER_ID
            -------------------------
            system            0
            com.follow.clash  0
        """.trimIndent()
        assertEquals(setOf("com.follow.clash"), XposedScopeController.parseScopeTable(table))

        val cmd = XposedScopeController.buildAddScopeCommand(
            listOf("com.tencent.mm", "android", "com.permguard.app", "bad pkg;rm -rf /"),
            forceStop = true
        )
        assertEquals(
            "/data/adb/lspd/cli scope add com.permguard.app com.tencent.mm/0 && (am force-stop com.tencent.mm 2>/dev/null || true)",
            cmd
        )

        val unknown = XposedScopeStatus(canInspect = false, cliAvailable = false, packages = emptySet())
        assertEquals(ScopeCheckState.UNKNOWN, unknown.stateFor("com.tencent.mm"))

        val inspected = XposedScopeStatus(canInspect = true, cliAvailable = false, packages = setOf("com.tencent.mm"))
        assertEquals(ScopeCheckState.IN_SCOPE, inspected.stateFor("com.tencent.mm"))
        assertEquals(ScopeCheckState.MISSING, inspected.stateFor("com.other.app"))
    }

    private fun audit(pkg: String, score: Int, hosts: List<String>, lastUpdate: Long = 1L) = AppAuditResult(
        pkg = pkg, appName = pkg, uid = 10100, isSystem = false, debuggable = false,
        versionName = "1", versionCode = 1L, sharedUid = null,
        permissions = emptyList(), grantedPermissions = emptyList(), dataTypes = emptyList(),
        trackerHosts = hosts, reviewHosts = emptyList(), functionalHosts = emptyList(),
        commandEndpoints = emptyList(), trackerSdks = emptyList(), category = Category.OTHER,
        vendor = null, score = score, scoreReasons = emptyMap(), recommendations = emptyList(),
        lastUpdateTime = lastUpdate
    )

    @Test
    fun noirScanStore_upsertReplacesEntryAndRecomputesTotals() {
        val created = NoirScanStore.upsert(null, audit("com.a", 18, listOf("alog.umeng.com")))!!
        assertEquals(1, created.candidatePackages)
        assertEquals(1, created.highRiskCount)
        assertEquals(listOf("com.a"), created.apps.map { it.pkg })
        assertEquals(listOf("alog.umeng.com"), created.uniqueTrackerDomains)

        val base = ScanSummary(
            scannedAtMillis = 1L, totalPackagesOnDevice = 10, candidatePackages = 2, highRiskCount = 1,
            uniqueTrackerDomains = listOf("alog.umeng.com"),
            apps = listOf(audit("com.a", 20, listOf("alog.umeng.com")), audit("com.b", 3, emptyList()))
        )
        val merged = NoirScanStore.upsert(base, audit("com.a", 4, emptyList()))!!
        assertEquals(0, merged.highRiskCount)
        assertTrue(merged.uniqueTrackerDomains.isEmpty())
        assertEquals(listOf("com.a", "com.b"), merged.apps.map { it.pkg })

        val added = NoirScanStore.upsert(base, audit("com.c", 30, listOf("api.ad.xiaomi.com")))!!
        assertEquals(3, added.candidatePackages)
        assertEquals("com.c", added.apps.first().pkg)
        assertEquals(listOf("alog.umeng.com", "api.ad.xiaomi.com"), added.uniqueTrackerDomains)
    }

    @Test
    fun hookEventArchive_mergesDedupesAndDropsExpiredOrCleared() {
        val now = 10L * 24 * 3600 * 1000
        val old = PermEvent(ts = now - 8L * 24 * 3600 * 1000, pkg = "com.a", op = "TRACKER_BLOCK", action = "DENY", detail = "x")
        val e1 = PermEvent(ts = now - 1000, pkg = "com.a", op = "TRACKER_BLOCK", action = "DENY", detail = "alog.umeng.com")
        val e2 = PermEvent(ts = now - 500, pkg = "com.b", op = "MOTION_SENSORS", action = "IGNORE", detail = "accel")
        val merged = HookEventArchive.mergeEvents(listOf(old, e1), listOf(e1, e2), now, cutoffTs = 0L)
        assertEquals(listOf(e2, e1), merged)

        val afterClear = HookEventArchive.mergeEvents(listOf(e1, e2), emptyList(), now, cutoffTs = now - 700)
        assertEquals(listOf(e2), afterClear)
    }

    @Test
    fun trackerAnalytics_andScanHistoryDiff_workAccurately() {
        val parsed = TrackerAnalytics.parseDetail("alog.umeng.com/v1 (umeng.com)")
        assertEquals("alog.umeng.com/v1", parsed.host)
        assertEquals("umeng.com", parsed.rule)
        assertEquals("alog.umeng.com", TrackerAnalytics.hostOnly(parsed.host))

        val now = 1_800_000_000_000L
        val events = listOf(
            PermEvent(ts = now - 1000L, pkg = "com.a", op = "TRACKER_BLOCK", action = "DENY", detail = "alog.umeng.com (umeng.com)", count = 3),
            PermEvent(ts = now - 2000L, pkg = "com.b", op = "TRACKER_BLOCK", action = "DENY", detail = "alog.umeng.com (umeng.com)", count = 2),
            PermEvent(ts = now - 3000L, pkg = "com.b", op = "TRACKER_BLOCK", action = "DENY", detail = "api.ad.xiaomi.com (ad.xiaomi.com)", count = 1),
            PermEvent(ts = now - 3000L, pkg = "com.a", op = "READ_CLIPBOARD", action = "IGNORE", detail = "clip", count = 4),
            PermEvent(ts = now - 40L * 24 * 3600 * 1000L, pkg = "com.c", op = "TRACKER_BLOCK", action = "DENY", detail = "old.tracker.com", count = 10)
        )
        val summary = TrackerAnalytics.summarize(events, StatsRange.TODAY_24H, nowMs = now)
        assertEquals(6, summary.totalBlocked)
        assertEquals(2, summary.affectedApps)
        assertEquals("alog.umeng.com", summary.topHosts.first().host)
        assertEquals(5, summary.topHosts.first().count)
        assertEquals(2, summary.topHosts.first().appCount)

        val prev = ScanSummary(
            scannedAtMillis = 1000L, totalPackagesOnDevice = 10, candidatePackages = 1, highRiskCount = 0,
            uniqueTrackerDomains = listOf("a.track.com"),
            apps = listOf(audit("com.a", 5, listOf("a.track.com")))
        )
        val curr = ScanSummary(
            scannedAtMillis = 2000L, totalPackagesOnDevice = 12, candidatePackages = 2, highRiskCount = 1,
            uniqueTrackerDomains = listOf("b.track.com"),
            apps = listOf(audit("com.a", 5, emptyList()), audit("com.b", 20, listOf("b.track.com")))
        )
        val finalized = NoirScanStore.finalizeWithHistory(prev, curr)
        assertEquals(listOf("com.b"), finalized.lastDiff?.newHighRiskApps)
        assertEquals(listOf("b.track.com"), finalized.lastDiff?.newTrackerDomains)
        assertEquals(listOf("a.track.com"), finalized.lastDiff?.removedTrackerDomains)
        assertEquals(1, finalized.history.size)
        assertEquals(1, finalized.history.first().newDomainsCount)
    }

    @Test
    fun networkRuleMatcher_enforcesPathSegmentBoundary() {
        val blocked = setOf("api.example.com/ad", "cdn.example.com/track/")
        val allowed = setOf("api.example.com/ad/safe")

        assertEquals("api.example.com/ad", NetworkRuleMatcher.findBlockingRule("api.example.com", "/ad", blocked, allowed))
        assertEquals("api.example.com/ad", NetworkRuleMatcher.findBlockingRule("api.example.com", "/ad/banner", blocked, allowed))
        assertNull(NetworkRuleMatcher.findBlockingRule("api.example.com", "/address", blocked, allowed))
        assertNull(NetworkRuleMatcher.findBlockingRule("api.example.com", "/admin/config", blocked, allowed))
        assertNull(NetworkRuleMatcher.findBlockingRule("api.example.com", "/ad/safe/ping", blocked, allowed))
        assertEquals("api.example.com/ad", NetworkRuleMatcher.findBlockingRule("api.example.com", "/ad/safeguard", blocked, allowed))
        assertEquals("cdn.example.com/track/", NetworkRuleMatcher.findBlockingRule("cdn.example.com", "/track/v1", blocked, allowed))
        assertNull(NetworkRuleMatcher.findBlockingRule("cdn.example.com", "/tracker", blocked, allowed))
    }

    @Test
    fun domainsAndUrls_trackerSubdomainPriorityAndJsHostPreserved() {
        assertEquals(DomainClass.TRACKER, Domains.classify("crashlytics.firebase.com"))
        assertEquals(DomainClass.TRACKER, Domains.classify("analytics.firebase.com"))
        assertEquals(DomainClass.TRACKER, Domains.classify("log.umengcloud.com"))
        assertEquals(DomainClass.TRACKER, Domains.classify("ad.getui.com"))
        assertEquals(DomainClass.FUNCTIONAL, Domains.classify("fcm.googleapis.com"))
        assertEquals(DomainClass.FUNCTIONAL, Domains.classify("msg.umengcloud.com"))
        assertEquals(DomainClass.FUNCTIONAL, Domains.classify("google.com"))

        val cleaned = Urls.sanitize(
            listOf(
                "https://js.umeng.com/v1/report",
                "https://schemas.android.com/apk/res/android",
                "https://example.com/assets/logo.png"
            )
        )
        assertTrue("js.umeng.com should be preserved", "https://js.umeng.com/v1/report" in cleaned)
        assertFalse("schemas.android.com should be filtered", cleaned.any { "schemas.android.com" in it })
    }

    @Test
    fun noirAdvisorExposureClassifierTrackersAndReportFormatter() {
        val types = Exposure.dataTypes(
            listOf(
                "GET_INSTALLED_APPS",
                "BLUETOOTH_SCAN",
                "ACTIVITY_RECOGNITION",
                "READ_MEDIA_VISUAL_USER_SELECTED",
                "FOREGROUND_SERVICE_MEDIA_PROJECTION"
            )
        )
        assertTrue(DataType.APPS in types)
        assertTrue(DataType.LOCATION in types)
        assertTrue(DataType.FILES in types)
        assertTrue(DataType.SCREEN in types)

        val userRecs = Advisor.advise(
            pkg = "com.example.shop",
            isSystem = false,
            category = Category.SHOPPING,
            permissions = listOf("FOREGROUND_SERVICE_MEDIA_PROJECTION", "GET_INSTALLED_APPS"),
            dataTypes = listOf(DataType.SCREEN, DataType.APPS, DataType.IDENTITY),
            trackerHosts = listOf("alog.umeng.com", "ad.getui.com", "log.umengcloud.com"),
            commandEndpoints = emptyList(),
            allEndpoints = listOf("https://alog.umeng.com/v1")
        )
        val userActions = userRecs.map { it.action }.toSet()
        assertTrue(ActionType.APPOP_PROJECT_MEDIA in userActions)
        assertTrue(ActionType.BLOCK_CLIPBOARD in userActions)
        assertTrue(ActionType.BLOCK_TRACKER_DOMAINS in userActions)
        assertTrue(ActionType.HIDE_APP_LIST in userActions)
        assertTrue(ActionType.SPOOF_IDENTITY in userActions)

        val gmsRecs = Advisor.advise(
            pkg = "com.google.android.gms",
            isSystem = true,
            category = Category.SYSTEM,
            permissions = listOf("FOREGROUND_SERVICE_MEDIA_PROJECTION", "PACKAGE_USAGE_STATS"),
            dataTypes = listOf(DataType.APPS, DataType.IDENTITY),
            trackerHosts = listOf("crashlytics.firebase.com"),
            commandEndpoints = emptyList(),
            allEndpoints = listOf("https://crashlytics.firebase.com/v1")
        )
        assertTrue("GMS must be protected from auto-block advice", gmsRecs.isEmpty())

        assertEquals("Tencent", Classifier.vendor("com.tencent.mm"))
        assertEquals(Category.SOCIAL, Classifier.category("com.tencent.mm", emptyList()))
        assertEquals(Category.TELEMETRY, Classifier.category("com.miui.analytics", emptyList(), isSystem = true))

        val sdks = Trackers.fromEndpoints(listOf("https://alog.umeng.com/a", "https://crashlytics.firebase.com/b"))
        assertEquals(setOf("Firebase", "Umeng"), sdks)

        val report = buildNoirReportText(
            ScanSummary(
                scannedAtMillis = 1_800_000_000_000L,
                totalPackagesOnDevice = 50,
                candidatePackages = 1,
                highRiskCount = 1,
                uniqueTrackerDomains = listOf("alog.umeng.com"),
                apps = listOf(
                    audit("com.example.shop", 22, listOf("alog.umeng.com")).copy(
                        appName = "示例商城",
                        category = Category.SHOPPING,
                        trackerSdks = listOf("Umeng")
                    )
                )
            )
        )
        assertTrue(report.contains("PermGuard 隐私扫描报告（NOIR）"))
        assertTrue(report.contains("示例商城（com.example.shop）22 分"))
        assertTrue(report.contains("SDK：Umeng"))
        assertTrue(report.contains("· alog.umeng.com"))
    }

    @Test
    fun updateChecker_numericPreReleaseAndSha256Parsing() {
        assertTrue(UpdateChecker.isNewerVersion("v1.6.0-beta.10", "1.6.0-beta.2"))
        assertFalse(UpdateChecker.isNewerVersion("v1.6.0-beta.2", "1.6.0-beta.10"))
        assertTrue(UpdateChecker.isNewerVersion("v1.6.0", "1.6.0-beta.10"))

        val validHex = "A1B2C3D4E5F60718293A4B5C6D7E8F9011223344556677889900AABBCCDDEEFF"
        assertEquals(validHex.lowercase(), UpdateChecker.parseSha256Text("$validHex  PermGuard-v1.6.0-release.apk\n"))
        assertNull(UpdateChecker.parseSha256Text("too-short-hash  file.apk"))
        assertNull(UpdateChecker.parseSha256Text("zzzz" + "0".repeat(60)))

        val releaseJson = """
            {
              "tag_name": "v1.6.0",
              "name": "PermGuard v1.6.0",
              "body": "Release notes",
              "html_url": "https://github.com/Felix-Jung/PermGuard/releases/tag/v1.6.0",
              "assets": [
                {
                  "name": "PermGuard-v1.6.0-release.apk",
                  "browser_download_url": "https://example.com/PermGuard-v1.6.0-release.apk",
                  "size": 3670016
                },
                {
                  "name": "PermGuard-v1.6.0-release.apk.sha256",
                  "browser_download_url": "https://example.com/PermGuard-v1.6.0-release.apk.sha256",
                  "size": 96
                }
              ]
            }
        """.trimIndent()
        val parsed = UpdateChecker.parseLatestReleaseJson(releaseJson).getOrThrow()
        assertEquals("https://example.com/PermGuard-v1.6.0-release.apk.sha256", parsed.sha256DownloadUrl)
    }

    @Test
    fun noirScanSummary_roundTripsAllEnumValuesInJson() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val allActions = ActionType.entries.map { act ->
            Recommendation(pkg = "com.enum.test", action = act, risk = "MED", reason = act.label, autoSafe = false)
        }
        val apps = Category.entries.mapIndexed { idx, cat ->
            audit("com.enum.cat$idx", 10, listOf("alog.umeng.com")).copy(
                category = cat,
                dataTypes = DataType.entries,
                recommendations = if (idx == 0) allActions else emptyList()
            )
        }
        val original = ScanSummary(
            scannedAtMillis = 1_800_000_000_000L,
            totalPackagesOnDevice = apps.size,
            candidatePackages = apps.size,
            highRiskCount = 0,
            uniqueTrackerDomains = listOf("alog.umeng.com"),
            apps = apps
        )
        val encoded = json.encodeToString(ScanSummary.serializer(), original)
        val decoded = json.decodeFromString(ScanSummary.serializer(), encoded)
        assertEquals(Category.entries.toSet(), decoded.apps.map { it.category }.toSet())
        assertTrue(Category.PAYMENT in decoded.apps.map { it.category })
        assertEquals(DataType.entries, decoded.apps.first().dataTypes)
        val decodedActions = decoded.apps.first().recommendations.map { it.action }.toSet()
        assertEquals(ActionType.entries.toSet(), decodedActions)
        assertTrue(ActionType.APPOP_PROJECT_MEDIA in decodedActions)
        assertTrue(ActionType.BLOCK_CLIPBOARD in decodedActions)
    }
}
