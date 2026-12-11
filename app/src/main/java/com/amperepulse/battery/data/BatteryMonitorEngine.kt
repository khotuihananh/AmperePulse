package com.amperepulse.battery.data

import android.content.Context
import com.amperepulse.battery.domain.ActiveSessionState
import com.amperepulse.battery.domain.AppSettings
import com.amperepulse.battery.domain.BatteryChargeStatus
import com.amperepulse.battery.domain.BatteryMath
import com.amperepulse.battery.domain.BatterySample
import com.amperepulse.battery.domain.BatterySessionRecord
import com.amperepulse.battery.domain.ChartPoint
import com.amperepulse.battery.domain.DailyNetworkUsage
import com.amperepulse.battery.domain.MonitorUiState
import com.amperepulse.battery.domain.NetworkChartPoint
import com.amperepulse.battery.domain.NetworkMath
import com.amperepulse.battery.domain.NetworkSpeedSample
import com.amperepulse.battery.domain.NetworkUiState
import com.amperepulse.battery.domain.PluggedType
import com.amperepulse.battery.domain.RawBatterySnapshot
import com.amperepulse.battery.domain.RawNetworkSnapshot
import com.amperepulse.battery.domain.SessionType
import com.amperepulse.battery.service.BatteryNotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class BatteryMonitorEngine(context: Context) {

    private val appContext = context.applicationContext
    private val reader = AndroidBatteryReader(appContext)
    private val storage = BatteryStorage(appContext)
    private val networkReader = AndroidNetworkReader(appContext)
    private val networkStorage = NetworkStorage(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val tickMutex = Mutex()

    private var uiTickerJob: Job? = null
    private var serviceTickerJob: Job? = null

    private var networkCounterState = NetworkMath.SanitizedCounterState()
    private var localDailyUsage: MutableMap<String, DailyNetworkUsage> = LinkedHashMap()
    private var systemDailyCache: Map<String, DailyNetworkUsage> = emptyMap()
    private var lastSystemNetQueryMs: Long = 0L
    private var lastNetworkSaveMs: Long = 0L
    private var lastSavedDateKey: String? = null

    private val _uiState = MutableStateFlow(MonitorUiState())
    val uiState: StateFlow<MonitorUiState> = _uiState.asStateFlow()

    init {
        val (hwCap, hwSource) = reader.detectDesignCapacityMah()
        val settings = storage.loadSettings()
        val sessions = storage.loadSessions()
        val effectiveDesign = settings.designCapacityMahOverride ?: hwCap

        localDailyUsage = networkStorage.loadDailyUsage().toMutableMap()
        val nowWall = System.currentTimeMillis()
        val hasUsageAccess = networkReader.hasUsageAccessPermission()
        if (hasUsageAccess) {
            systemDailyCache = networkReader.querySystemDailyUsage(nowWall)
            lastSystemNetQueryMs = nowWall
        }
        val initialNetworkState = buildNetworkUiState(
            prevState = NetworkUiState(),
            latestSample = null,
            chartHistory = emptyList(),
            nowWallTimeMs = nowWall,
            hasUsageAccess = hasUsageAccess
        )

        _uiState.value = MonitorUiState(
            sessionHistory = sessions,
            lastChargeSession = sessions.firstOrNull { it.type == SessionType.CHARGE },
            lastDischargeSession = sessions.firstOrNull { it.type == SessionType.DISCHARGE },
            hardwareDesignCapacityMah = hwCap,
            hardwareDesignCapacitySource = hwSource,
            settings = settings,
            healthSummary = BatteryMath.computeHealthSummary(
                designCapacityMah = effectiveDesign,
                sessions = sessions,
                latestHardwareCounterUah = 0L,
                latestLevelPct = 0,
                dualCellMultiplier = settings.dualCellMultiplier
            ),
            networkState = initialNetworkState
        )
        // Take an immediate initial sample without blocking main thread long.
        scope.launch { sampleNow() }
    }

    fun startUiFallbackTicker() {
        if (uiTickerJob?.isActive == true) return
        uiTickerJob = scope.launch {
            while (isActive) {
                if (!_uiState.value.isServiceRunning) {
                    sampleNow()
                }
                delay(_uiState.value.settings.sampleIntervalMs)
            }
        }
    }

    fun stopUiFallbackTicker() {
        uiTickerJob?.cancel()
        uiTickerJob = null
    }

    fun startServiceTicker() {
        _uiState.value = _uiState.value.copy(isServiceRunning = true, lastServiceError = null)
        if (serviceTickerJob?.isActive == true) return
        serviceTickerJob = scope.launch {
            while (isActive) {
                sampleNow()
                delay(_uiState.value.settings.sampleIntervalMs)
            }
        }
    }

    fun stopServiceTicker() {
        serviceTickerJob?.cancel()
        serviceTickerJob = null
        _uiState.value = _uiState.value.copy(isServiceRunning = false)
    }

    fun setServiceError(error: String?) {
        _uiState.value = _uiState.value.copy(lastServiceError = error)
    }

    fun triggerImmediateSample() {
        scope.launch { sampleNow() }
    }

    suspend fun sampleNow() {
        val rawBattery = reader.readSnapshot()
        val rawNet = networkReader.readSnapshot()
        val hasUsageAccess = networkReader.hasUsageAccessPermission()
        val nowWall = rawNet.wallTimeMs
        val refreshedSys = if (hasUsageAccess &&
            (lastSystemNetQueryMs == 0L || nowWall - lastSystemNetQueryMs >= SYSTEM_NET_REFRESH_INTERVAL_MS)
        ) {
            networkReader.querySystemDailyUsage(nowWall).also {
                lastSystemNetQueryMs = nowWall
            }
        } else null

        tickMutex.withLock {
            if (refreshedSys != null) {
                systemDailyCache = refreshedSys
            }
            processSnapshotLocked(rawBattery, rawNet, hasUsageAccess)
        }
    }

    private fun processSnapshotLocked(
        raw: RawBatterySnapshot,
        rawNet: RawNetworkSnapshot,
        hasUsageAccess: Boolean
    ) {
        val prev = _uiState.value
        val settings = prev.settings
        val effectiveRawCurrent = when {
            raw.hasValidCurrentNow -> raw.rawCurrentNow
            raw.hasValidCurrentAvg -> raw.rawCurrentAvg
            else -> 0
        }

        val updatedCalibration = BatteryMath.updateCalibration(
            current = prev.calibration,
            rawCurrentNow = effectiveRawCurrent,
            status = raw.status,
            pluggedType = raw.pluggedType,
            levelPct = raw.levelPct,
            screenOn = raw.screenOn
        )

        val currentMa = BatteryMath.normalizeCurrentMa(
            rawCurrent = effectiveRawCurrent,
            unitMode = settings.unitMode,
            polarityMode = settings.polarityMode,
            calibration = updatedCalibration,
            status = raw.status,
            dualCellMultiplier = settings.dualCellMultiplier
        )

        val avgCurrentMa = BatteryMath.normalizeCurrentMa(
            rawCurrent = raw.rawCurrentAvg,
            unitMode = settings.unitMode,
            polarityMode = settings.polarityMode,
            calibration = updatedCalibration,
            status = raw.status,
            dualCellMultiplier = settings.dualCellMultiplier
        )

        val powerWatts = BatteryMath.computePowerWatts(currentMa, raw.voltageMv)

        val sample = BatterySample(
            wallTimeMs = raw.wallTimeMs,
            elapsedRealtimeMs = raw.elapsedRealtimeMs,
            rawCurrentNow = raw.rawCurrentNow,
            rawCurrentAvg = raw.rawCurrentAvg,
            currentMa = currentMa,
            avgCurrentMa = avgCurrentMa,
            voltageMv = raw.voltageMv,
            temperatureC = raw.temperatureC,
            powerWatts = powerWatts,
            levelPct = raw.levelPct,
            status = raw.status,
            pluggedType = raw.pluggedType,
            healthStatus = raw.healthStatus,
            technology = raw.technology,
            screenOn = raw.screenOn,
            chargeCounterUah = raw.chargeCounterUah,
            sysfsCurrentNowRaw = raw.sysfsCurrentNowRaw
        )

        val chartHistory = (prev.chartHistory + ChartPoint(
            timestampMs = raw.wallTimeMs,
            currentMa = currentMa,
            voltageMv = raw.voltageMv,
            temperatureC = raw.temperatureC,
            powerWatts = powerWatts
        )).takeLast(MAX_CHART_POINTS)

        val isPluggedCharging = raw.pluggedType != PluggedType.NONE &&
            (raw.status == BatteryChargeStatus.CHARGING || raw.status == BatteryChargeStatus.FULL)
        val desiredSessionType = if (isPluggedCharging) SessionType.CHARGE else SessionType.DISCHARGE

        var updatedHistory = prev.sessionHistory
        var lastCharge = prev.lastChargeSession
        var lastDischarge = prev.lastDischargeSession
        var alarmTriggered = prev.chargeAlarmTriggeredForSession

        val currentSession = prev.activeSession
        val nextSession: ActiveSessionState = if (currentSession == null) {
            alarmTriggered = false
            newSession(desiredSessionType, sample)
        } else if (currentSession.type != desiredSessionType) {
            // Finalize and persist the previous session if meaningful (>= 20s or >= 1%)
            val finalized = finalizeSession(currentSession)
            if (shouldPersistSession(finalized)) {
                updatedHistory = (listOf(finalized) + updatedHistory).take(250)
                storage.saveSessions(updatedHistory)
                if (finalized.type == SessionType.CHARGE) lastCharge = finalized else lastDischarge = finalized
            }
            alarmTriggered = false
            newSession(desiredSessionType, sample)
        } else {
            advanceSession(currentSession, sample)
        }

        // Check Charge Alarm
        if (nextSession.type == SessionType.CHARGE &&
            settings.chargeAlarmEnabled &&
            !alarmTriggered &&
            sample.levelPct >= settings.chargeAlarmPercent
        ) {
            alarmTriggered = true
            BatteryNotificationHelper.showChargeAlarm(
                context = appContext,
                levelPct = sample.levelPct,
                playSound = settings.chargeAlarmSound,
                vibrate = settings.chargeAlarmVibrate
            )
        }

        val effectiveDesign = settings.designCapacityMahOverride ?: prev.hardwareDesignCapacityMah
        val healthSummary = BatteryMath.computeHealthSummary(
            designCapacityMah = effectiveDesign,
            sessions = updatedHistory,
            latestHardwareCounterUah = raw.chargeCounterUah,
            latestLevelPct = raw.levelPct,
            dualCellMultiplier = settings.dualCellMultiplier
        )

        val nextNetworkState = processNetworkLocked(
            prevNet = prev.networkState,
            rawNet = rawNet,
            hasUsageAccess = hasUsageAccess
        )

        _uiState.value = prev.copy(
            latestSample = sample,
            chartHistory = chartHistory,
            activeSession = nextSession,
            lastChargeSession = lastCharge,
            lastDischargeSession = lastDischarge,
            sessionHistory = updatedHistory,
            healthSummary = healthSummary,
            calibration = updatedCalibration,
            chargeAlarmTriggeredForSession = alarmTriggered,
            networkState = nextNetworkState
        )
    }

    private fun processNetworkLocked(
        prevNet: NetworkUiState,
        rawNet: RawNetworkSnapshot,
        hasUsageAccess: Boolean
    ): NetworkUiState {
        val (nextCounterState, delta) = NetworkMath.stepCounter(networkCounterState, rawNet)
        networkCounterState = nextCounterState

        val speedSample = NetworkSpeedSample(
            wallTimeMs = rawNet.wallTimeMs,
            elapsedRealtimeMs = rawNet.elapsedRealtimeMs,
            connectionType = rawNet.connectionType,
            networkLabel = rawNet.networkLabel,
            downloadBytesPerSec = delta.downloadBytesPerSec,
            uploadBytesPerSec = delta.uploadBytesPerSec
        )

        val nextChart = (prevNet.chartHistory + NetworkChartPoint(
            timestampMs = rawNet.wallTimeMs,
            downloadBytesPerSec = delta.downloadBytesPerSec,
            uploadBytesPerSec = delta.uploadBytesPerSec
        )).takeLast(MAX_CHART_POINTS)

        val todayKey = NetworkMath.dateKeyFor(rawNet.wallTimeMs)
        val todayStartMs = NetworkMath.dayStartMsFor(rawNet.wallTimeMs)
        val existingToday = localDailyUsage[todayKey]
            ?: DailyNetworkUsage(todayKey, todayStartMs, 0L, 0L)

        val updatedToday = existingToday.copy(
            mobileBytes = existingToday.mobileBytes + delta.mobileDeltaBytes,
            wifiBytes = existingToday.wifiBytes + delta.wifiDeltaBytes
        )
        localDailyUsage[todayKey] = updatedToday

        val dateChanged = lastSavedDateKey != null && lastSavedDateKey != todayKey
        if (dateChanged ||
            lastNetworkSaveMs == 0L ||
            rawNet.wallTimeMs - lastNetworkSaveMs >= NETWORK_SAVE_INTERVAL_MS
        ) {
            networkStorage.saveDailyUsage(localDailyUsage.values)
            lastNetworkSaveMs = rawNet.wallTimeMs
            lastSavedDateKey = todayKey
        }

        return buildNetworkUiState(
            prevState = prevNet,
            latestSample = speedSample,
            chartHistory = nextChart,
            nowWallTimeMs = rawNet.wallTimeMs,
            hasUsageAccess = hasUsageAccess
        )
    }

    private fun buildNetworkUiState(
        prevState: NetworkUiState,
        latestSample: NetworkSpeedSample?,
        chartHistory: List<NetworkChartPoint>,
        nowWallTimeMs: Long,
        hasUsageAccess: Boolean
    ): NetworkUiState {
        val todayKey = NetworkMath.dateKeyFor(nowWallTimeMs)
        val todayStartMs = NetworkMath.dayStartMsFor(nowWallTimeMs)

        val allKeys = LinkedHashSet<String>().apply {
            add(todayKey)
            addAll(localDailyUsage.keys)
            addAll(systemDailyCache.keys)
        }

        val merged = allKeys.map { key ->
            val local = localDailyUsage[key]
            val sys = systemDailyCache[key]
            val dayStart = local?.dayStartMs ?: sys?.dayStartMs ?: todayStartMs
            val mobileBytes = if (hasUsageAccess && sys != null) {
                // If local counter previously recorded a TrafficStats spike far above OS NetworkStatsManager,
                // trust the OS bucket and repair the cached local entry.
                if (local != null && local.mobileBytes > sys.mobileBytes + 50_000_000L) {
                    localDailyUsage[key] = local.copy(mobileBytes = sys.mobileBytes)
                    sys.mobileBytes
                } else {
                    max(local?.mobileBytes ?: 0L, sys.mobileBytes)
                }
            } else {
                local?.mobileBytes ?: 0L
            }
            val wifiBytes = if (hasUsageAccess && sys != null) {
                if (local != null && local.wifiBytes > sys.wifiBytes + 50_000_000L) {
                    localDailyUsage[key] = local.copy(wifiBytes = sys.wifiBytes)
                    sys.wifiBytes
                } else {
                    max(local?.wifiBytes ?: 0L, sys.wifiBytes)
                }
            } else {
                local?.wifiBytes ?: 0L
            }
            DailyNetworkUsage(
                dateKey = key,
                dayStartMs = dayStart,
                mobileBytes = mobileBytes,
                wifiBytes = wifiBytes
            )
        }.sortedByDescending { it.dayStartMs }

        val todayUsage = merged.firstOrNull { it.dateKey == todayKey }
            ?: DailyNetworkUsage(todayKey, todayStartMs, 0L, 0L)
        val monthSummary = NetworkMath.computeThisMonthSummary(merged, nowWallTimeMs)

        return prevState.copy(
            latestSample = latestSample ?: prevState.latestSample,
            chartHistory = chartHistory,
            todayUsage = todayUsage,
            dailyHistory = merged.take(35),
            thisMonthSummary = monthSummary,
            hasUsageAccessPermission = hasUsageAccess
        )
    }

    private fun newSession(type: SessionType, sample: BatterySample): ActiveSessionState {
        return ActiveSessionState(
            id = UUID.randomUUID().toString().take(8),
            type = type,
            startWallTimeMs = sample.wallTimeMs,
            lastUpdateWallTimeMs = sample.wallTimeMs,
            startElapsedMs = sample.elapsedRealtimeMs,
            lastElapsedMs = sample.elapsedRealtimeMs,
            startLevelPct = sample.levelPct,
            currentLevelPct = sample.levelPct,
            minTempC = sample.temperatureC,
            maxTempC = sample.temperatureC,
            peakCurrentMa = abs(sample.currentMa),
            peakPowerWatts = abs(sample.powerWatts)
        )
    }

    private fun advanceSession(
        session: ActiveSessionState,
        sample: BatterySample
    ): ActiveSessionState {
        val dtMs = (sample.elapsedRealtimeMs - session.lastElapsedMs).coerceAtLeast(0L)
        val clampedDtMs = dtMs.coerceAtMost(120_000L)
        val absMa = abs(sample.currentMa)
        val deltaMah = BatteryMath.integrateMah(absMa, clampedDtMs)

        val addOnMs = if (sample.screenOn) clampedDtMs else 0L
        val addOffMs = if (!sample.screenOn) clampedDtMs else 0L
        val addOnMah = if (sample.screenOn) deltaMah else 0.0
        val addOffMah = if (!sample.screenOn) deltaMah else 0.0

        return session.copy(
            lastUpdateWallTimeMs = sample.wallTimeMs,
            lastElapsedMs = sample.elapsedRealtimeMs,
            currentLevelPct = sample.levelPct,
            totalMah = session.totalMah + deltaMah,
            screenOnDurationMs = session.screenOnDurationMs + addOnMs,
            screenOffDurationMs = session.screenOffDurationMs + addOffMs,
            screenOnMah = session.screenOnMah + addOnMah,
            screenOffMah = session.screenOffMah + addOffMah,
            sumAbsCurrentWeighted = session.sumAbsCurrentWeighted + (absMa * clampedDtMs),
            totalWeightedDurationMs = session.totalWeightedDurationMs + clampedDtMs,
            peakCurrentMa = max(session.peakCurrentMa, absMa),
            peakPowerWatts = max(session.peakPowerWatts, abs(sample.powerWatts)),
            minTempC = min(session.minTempC, sample.temperatureC),
            maxTempC = max(session.maxTempC, sample.temperatureC)
        )
    }

    private fun finalizeSession(session: ActiveSessionState): BatterySessionRecord {
        val estCap = if (session.type == SessionType.CHARGE) {
            BatteryMath.estimateCapacityFromCharge(session.totalMah, session.deltaPercent)
        } else null

        return BatterySessionRecord(
            id = session.id,
            type = session.type,
            startTimeMs = session.startWallTimeMs,
            endTimeMs = session.lastUpdateWallTimeMs,
            startLevelPct = session.startLevelPct,
            endLevelPct = session.currentLevelPct,
            mahAmount = session.totalMah,
            screenOnDurationMs = session.screenOnDurationMs,
            screenOffDurationMs = session.screenOffDurationMs,
            screenOnMah = session.screenOnMah,
            screenOffMah = session.screenOffMah,
            avgCurrentMa = session.avgCurrentMa,
            peakCurrentMa = session.peakCurrentMa,
            peakPowerWatts = session.peakPowerWatts,
            minTempC = session.minTempC,
            maxTempC = session.maxTempC,
            estimatedCapacityMah = estCap
        )
    }

    private fun shouldPersistSession(record: BatterySessionRecord): Boolean {
        return record.durationMs >= 20_000L || record.deltaPercent >= 1
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        scope.launch {
            tickMutex.withLock {
                val prev = _uiState.value
                val newSettings = transform(prev.settings)
                storage.saveSettings(newSettings)
                val effectiveDesign = newSettings.designCapacityMahOverride ?: prev.hardwareDesignCapacityMah
                val latest = prev.latestSample
                val newHealth = BatteryMath.computeHealthSummary(
                    designCapacityMah = effectiveDesign,
                    sessions = prev.sessionHistory,
                    latestHardwareCounterUah = latest?.chargeCounterUah ?: 0L,
                    latestLevelPct = latest?.levelPct ?: 0,
                    dualCellMultiplier = newSettings.dualCellMultiplier
                )
                // Re-enable alarm if user raised the target above current %
                val resetAlarm = if (latest != null && newSettings.chargeAlarmPercent > latest.levelPct) {
                    false
                } else prev.chargeAlarmTriggeredForSession

                _uiState.value = prev.copy(
                    settings = newSettings,
                    healthSummary = newHealth,
                    chargeAlarmTriggeredForSession = resetAlarm
                )
            }
            sampleNow()
        }
    }

    fun resetCurrentSession() {
        scope.launch {
            tickMutex.withLock {
                val prev = _uiState.value
                val latest = prev.latestSample ?: return@withLock
                val isPluggedCharging = latest.pluggedType != PluggedType.NONE &&
                    (latest.status == BatteryChargeStatus.CHARGING || latest.status == BatteryChargeStatus.FULL)
                val type = if (isPluggedCharging) SessionType.CHARGE else SessionType.DISCHARGE
                _uiState.value = prev.copy(
                    activeSession = newSession(type, latest),
                    chargeAlarmTriggeredForSession = false
                )
            }
        }
    }

    fun clearHistory() {
        scope.launch {
            tickMutex.withLock {
                storage.clearSessions()
                val prev = _uiState.value
                val effectiveDesign = prev.settings.designCapacityMahOverride ?: prev.hardwareDesignCapacityMah
                val latest = prev.latestSample
                _uiState.value = prev.copy(
                    sessionHistory = emptyList(),
                    lastChargeSession = null,
                    lastDischargeSession = null,
                    healthSummary = BatteryMath.computeHealthSummary(
                        designCapacityMah = effectiveDesign,
                        sessions = emptyList(),
                        latestHardwareCounterUah = latest?.chargeCounterUah ?: 0L,
                        latestLevelPct = latest?.levelPct ?: 0,
                        dualCellMultiplier = prev.settings.dualCellMultiplier
                    )
                )
            }
        }
    }

    fun refreshNetworkUsageStats() {
        scope.launch {
            val nowWall = System.currentTimeMillis()
            val hasUsageAccess = networkReader.hasUsageAccessPermission()
            val refreshedSys = if (hasUsageAccess) {
                networkReader.querySystemDailyUsage(nowWall)
            } else emptyMap()

            tickMutex.withLock {
                systemDailyCache = refreshedSys
                lastSystemNetQueryMs = nowWall
                val prev = _uiState.value
                _uiState.value = prev.copy(
                    networkState = buildNetworkUiState(
                        prevState = prev.networkState,
                        latestSample = prev.networkState.latestSample,
                        chartHistory = prev.networkState.chartHistory,
                        nowWallTimeMs = nowWall,
                        hasUsageAccess = hasUsageAccess
                    )
                )
            }
        }
    }

    fun clearTodayNetworkUsage() {
        scope.launch {
            tickMutex.withLock {
                val nowWall = System.currentTimeMillis()
                val todayKey = NetworkMath.dateKeyFor(nowWall)
                val todayStartMs = NetworkMath.dayStartMsFor(nowWall)
                localDailyUsage[todayKey] = DailyNetworkUsage(todayKey, todayStartMs, 0L, 0L)
                networkStorage.saveDailyUsage(localDailyUsage.values)
                val prev = _uiState.value
                _uiState.value = prev.copy(
                    networkState = buildNetworkUiState(
                        prevState = prev.networkState,
                        latestSample = prev.networkState.latestSample,
                        chartHistory = prev.networkState.chartHistory,
                        nowWallTimeMs = nowWall,
                        hasUsageAccess = networkReader.hasUsageAccessPermission()
                    )
                )
            }
        }
    }

    fun clearNetworkHistory() {
        scope.launch {
            tickMutex.withLock {
                localDailyUsage.clear()
                systemDailyCache = emptyMap()
                networkStorage.clearDailyUsage()
                val prev = _uiState.value
                val nowWall = System.currentTimeMillis()
                _uiState.value = prev.copy(
                    networkState = buildNetworkUiState(
                        prevState = prev.networkState,
                        latestSample = prev.networkState.latestSample,
                        chartHistory = prev.networkState.chartHistory,
                        nowWallTimeMs = nowWall,
                        hasUsageAccess = networkReader.hasUsageAccessPermission()
                    )
                )
            }
        }
    }

    fun exportCsv(): String = BatterySessionCodec.exportCsv(_uiState.value.sessionHistory)

    companion object {
        private const val MAX_CHART_POINTS = 90
        private const val SYSTEM_NET_REFRESH_INTERVAL_MS = 15_000L
        private const val NETWORK_SAVE_INTERVAL_MS = 10_000L
    }
}
