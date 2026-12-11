package com.ghostrun.app.xposed

import android.health.connect.AggregateRecordsRequest
import android.health.connect.AggregateRecordsResponse
import android.health.connect.HealthConnectException
import android.health.connect.HealthConnectManager
import android.health.connect.LocalTimeRangeFilter
import android.health.connect.ReadRecordsRequest
import android.health.connect.ReadRecordsRequestUsingFilters
import android.health.connect.ReadRecordsResponse
import android.health.connect.TimeInstantRangeFilter
import android.health.connect.TimeRangeFilter
import android.health.connect.datatypes.AggregationType
import android.health.connect.datatypes.DataOrigin
import android.health.connect.datatypes.Device
import android.health.connect.datatypes.HeartRateRecord
import android.health.connect.datatypes.Metadata
import android.os.Build
import android.os.OutcomeReceiver
import android.util.Log
import androidx.annotation.RequiresApi
import com.ghostrun.core.sim.HeartRateInterceptionAction
import com.ghostrun.core.sim.HeartRateInterceptionPlanner
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.Executor

/**
 * Health Connect 心率双向拦截器（Android 14+ / API 34+）。
 *
 * 拦截 [HealthConnectManager.readRecords] 与 [HealthConnectManager.aggregate]：
 * - [HeartRateInterceptionAction.REWRITE_EXISTING]：真实外设已写入记录时，保留原始 DataOrigin/Device/时间戳，原地改写 BPM；
 * - [HeartRateInterceptionAction.INJECT_SYNTHETIC]：FORCE_INJECT 模式下若原始为空，构造 com.mi.health 同源心率记录；
 * - [HeartRateInterceptionAction.PASS_THROUGH_EMPTY] / [HeartRateInterceptionAction.BYPASS]：按策略安全透传。
 */
internal object HealthConnectHeartRateHook {

    private const val TAG = "GhostRunHealthConnect"
    private const val DEFAULT_ORIGIN_PACKAGE = "com.mi.health"
    private const val DEFAULT_QUERY_WINDOW_MS = 60_000L
    private const val MAX_QUERY_WINDOW_MS = 60 * 60 * 1000L

    fun install(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Log.i(TAG, "Skip HealthConnect hooks: SDK=" + Build.VERSION.SDK_INT + " < 34")
            return
        }
        installApi34(hookFn)
    }

    private fun stableHookId(method: Method): String =
        "healthconnect." + method.name + "(" + method.parameterTypes.joinToString(",") { it.name } + ")"

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun installApi34(hookFn: (Method, String, XposedInterface.Hooker) -> Unit) {
        try {
            val managerClass = HealthConnectManager::class.java
            var hookedCount = 0

            for (method in managerClass.declaredMethods) {
                when (method.name) {
                    "readRecords" -> {
                        if (isThreeArgCallbackMethod(method, ReadRecordsRequest::class.java)) {
                            hookFn(method, stableHookId(method), ReadRecordsHooker)
                            hookedCount++
                        }
                    }
                    "aggregate" -> {
                        if (isThreeArgCallbackMethod(method, AggregateRecordsRequest::class.java)) {
                            hookFn(method, stableHookId(method), AggregateRecordsHooker)
                            hookedCount++
                        }
                    }
                }
            }

            Log.i(TAG, "HealthConnectManager hooks installed: hookedMethods=" + hookedCount)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to install HealthConnectManager hooks", t)
        }
    }

    private fun isThreeArgCallbackMethod(method: Method, firstParamClass: Class<*>): Boolean {
        val params = method.parameterTypes
        return params.size == 3 &&
            firstParamClass.isAssignableFrom(params[0]) &&
            Executor::class.java.isAssignableFrom(params[1]) &&
            OutcomeReceiver::class.java.isAssignableFrom(params[2])
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private object ReadRecordsHooker : XposedInterface.Hooker {
        override fun intercept(chain: XposedInterface.Chain): Any? {
            val request = chain.args.getOrNull(0) as? ReadRecordsRequest<*>
            @Suppress("UNCHECKED_CAST")
            val receiver = chain.args.getOrNull(2) as? OutcomeReceiver<ReadRecordsResponse<*>, HealthConnectException>
            if (request == null || receiver == null) {
                return chain.proceed()
            }
            if (request.recordType != HeartRateRecord::class.java) {
                return chain.proceed()
            }

            val strategy = SensorHub.currentHeartRateStrategy
            val liveHr = SensorHub.currentHeartRateBpm
            val simRunning = SensorHub.isRunning
            Log.i(
                TAG,
                "Intercepted readRecords(HeartRateRecord): strategy=$strategy, simRunning=$simRunning, liveHr=$liveHr",
            )

            if (strategy == "DISABLED") {
                Log.i(TAG, "readRecords(HeartRateRecord) bypassed: strategy=DISABLED")
                return chain.proceed()
            }

            val wrapped = object : OutcomeReceiver<ReadRecordsResponse<*>, HealthConnectException> {
                override fun onResult(result: ReadRecordsResponse<*>) {
                    val finalResponse = try {
                        processReadRecordsResponse(request, result)
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed to process HeartRateRecord response, passing through original", t)
                        result
                    }
                    receiver.onResult(finalResponse)
                }

                override fun onError(error: HealthConnectException) {
                    Log.w(TAG, "readRecords(HeartRateRecord) onError: code=${error.errorCode}, msg=${error.message}")
                    receiver.onError(error)
                }
            }

            val newArgs = chain.args.toTypedArray()
            newArgs[2] = wrapped
            return chain.proceed(newArgs)
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private object AggregateRecordsHooker : XposedInterface.Hooker {
        override fun intercept(chain: XposedInterface.Chain): Any? {
            val request = chain.args.getOrNull(0) as? AggregateRecordsRequest<*>
            @Suppress("UNCHECKED_CAST")
            val receiver = chain.args.getOrNull(2) as? OutcomeReceiver<AggregateRecordsResponse<*>, HealthConnectException>
            if (request == null || receiver == null || !isHeartRateAggregateRequest(request)) {
                return chain.proceed()
            }

            val strategy = SensorHub.currentHeartRateStrategy
            if (strategy == "DISABLED") {
                Log.i(TAG, "aggregate(HeartRate) bypassed: strategy=DISABLED")
                return chain.proceed()
            }

            Log.i(
                TAG,
                "Intercepted aggregate(HeartRate): strategy=$strategy, simRunning=${SensorHub.isRunning}, liveHr=${SensorHub.currentHeartRateBpm}",
            )

            val wrapped = object : OutcomeReceiver<AggregateRecordsResponse<*>, HealthConnectException> {
                override fun onResult(result: AggregateRecordsResponse<*>) {
                    val finalResponse = try {
                        processAggregateResponse(request, result)
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed to process HeartRate aggregate response, passing through original", t)
                        result
                    }
                    receiver.onResult(finalResponse)
                }

                override fun onError(error: HealthConnectException) {
                    Log.w(TAG, "aggregate(HeartRate) onError: code=${error.errorCode}, msg=${error.message}")
                    receiver.onError(error)
                }
            }

            val newArgs = chain.args.toTypedArray()
            newArgs[2] = wrapped
            return chain.proceed(newArgs)
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun processReadRecordsResponse(
        request: ReadRecordsRequest<*>,
        response: ReadRecordsResponse<*>,
    ): ReadRecordsResponse<*> {
        val originalRecords = response.records.filterIsInstance<HeartRateRecord>()
        val action = HeartRateInterceptionPlanner.decideAction(
            strategyName = SensorHub.currentHeartRateStrategy,
            isRunning = SensorHub.isRunning,
            liveHeartRateBpm = SensorHub.currentHeartRateBpm,
            hasRealRecords = originalRecords.isNotEmpty(),
        )

        return when (action) {
            HeartRateInterceptionAction.BYPASS,
            HeartRateInterceptionAction.PASS_THROUGH_NOT_RUNNING,
            HeartRateInterceptionAction.PASS_THROUGH_EMPTY -> {
                Log.i(
                    TAG,
                    "readRecords pass-through: action=$action, origRecords=${originalRecords.size}, simRunning=${SensorHub.isRunning}, liveHr=${SensorHub.currentHeartRateBpm}",
                )
                response
            }

            HeartRateInterceptionAction.REWRITE_EXISTING -> {
                val rewritten = rewriteExistingRecords(originalRecords)
                val (totalSamples, minBpm, maxBpm) = summarizeRecords(rewritten)
                val origins = rewritten.mapNotNull { it.metadata.dataOrigin.packageName }.distinct()
                Log.i(
                    TAG,
                    "HeartRate INJECTED (REWRITE_EXISTING): records=${rewritten.size}, samples=$totalSamples, origins=$origins, bpm=$minBpm..$maxBpm, liveHr=${SensorHub.currentHeartRateBpm}",
                )
                replaceResponseRecords(response, rewritten)
            }

            HeartRateInterceptionAction.INJECT_SYNTHETIC -> {
                val synthetic = synthesizeHeartRateRecord(request)
                val (totalSamples, minBpm, maxBpm) = summarizeRecords(listOf(synthetic))
                val origin = synthetic.metadata.dataOrigin.packageName
                Log.i(
                    TAG,
                    "HeartRate INJECTED (FORCE_INJECT): origin=$origin, samples=$totalSamples, window=${synthetic.startTime}..${synthetic.endTime}, bpm=$minBpm..$maxBpm, liveHr=${SensorHub.currentHeartRateBpm}",
                )
                replaceResponseRecords(response, listOf(synthetic))
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun rewriteExistingRecords(records: List<HeartRateRecord>): List<HeartRateRecord> {
        val liveHr = SensorHub.currentHeartRateBpm
        return records.map { orig ->
            val rewrittenSamples = if (orig.samples.isNotEmpty()) {
                orig.samples.map { sample ->
                    val targetBpm = SensorHub.resolveHeartRateAt(sample.time.toEpochMilli(), liveHr)
                    HeartRateRecord.HeartRateSample(targetBpm.toLong(), sample.time)
                }
            } else {
                val targetBpm = SensorHub.resolveHeartRateAt(orig.endTime.toEpochMilli(), liveHr)
                listOf(HeartRateRecord.HeartRateSample(targetBpm.toLong(), orig.endTime))
            }

            HeartRateRecord.Builder(
                orig.metadata,
                orig.startTime,
                orig.endTime,
                rewrittenSamples,
            ).apply {
                setStartZoneOffset(orig.startZoneOffset)
                setEndZoneOffset(orig.endZoneOffset)
            }.build()
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun synthesizeHeartRateRecord(request: ReadRecordsRequest<*>): HeartRateRecord {
        val filters = request as? ReadRecordsRequestUsingFilters<*>
        val (startMs, endMs) = resolveTimeWindowMillis(filters?.timeRangeFilter)
        val originPackage = filters?.dataOrigins?.firstOrNull()?.packageName ?: DEFAULT_ORIGIN_PACKAGE

        val timestamps = HeartRateInterceptionPlanner.synthesizeSampleTimestamps(startMs, endMs)
        val liveHr = SensorHub.currentHeartRateBpm
        val samples = timestamps.map { ts ->
            val bpm = SensorHub.resolveHeartRateAt(ts, liveHr)
            HeartRateRecord.HeartRateSample(bpm.toLong(), Instant.ofEpochMilli(ts))
        }

        val zoneOffset = ZoneId.systemDefault().rules.getOffset(Instant.ofEpochMilli(endMs))
        val metadata = Metadata.Builder()
            .setDataOrigin(DataOrigin.Builder().setPackageName(originPackage).build())
            .setDevice(
                Device.Builder()
                    .setType(Device.DEVICE_TYPE_FITNESS_BAND)
                    .setManufacturer("Xiaomi")
                    .setModel("Xiaomi Smart Band")
                    .build(),
            )
            .setRecordingMethod(Metadata.RECORDING_METHOD_AUTOMATICALLY_RECORDED)
            .setClientRecordId("ghostrun_hr_${startMs}_${endMs}")
            .build()

        return HeartRateRecord.Builder(
            metadata,
            Instant.ofEpochMilli(startMs),
            Instant.ofEpochMilli(endMs),
            samples,
        )
            .setStartZoneOffset(zoneOffset)
            .setEndZoneOffset(zoneOffset)
            .build()
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun resolveTimeWindowMillis(filter: TimeRangeFilter?): Pair<Long, Long> {
        val nowMs = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val (rawStart, rawEnd) = when (filter) {
            is TimeInstantRangeFilter -> {
                val end = (filter.endTime?.toEpochMilli() ?: nowMs).coerceAtMost(nowMs)
                val start = filter.startTime?.toEpochMilli() ?: (end - DEFAULT_QUERY_WINDOW_MS)
                start to end
            }
            is LocalTimeRangeFilter -> {
                val end = (filter.endTime?.atZone(zone)?.toInstant()?.toEpochMilli() ?: nowMs).coerceAtMost(nowMs)
                val start = filter.startTime?.atZone(zone)?.toInstant()?.toEpochMilli() ?: (end - DEFAULT_QUERY_WINDOW_MS)
                start to end
            }
            else -> (nowMs - DEFAULT_QUERY_WINDOW_MS) to nowMs
        }

        val clampedEnd = rawEnd.coerceAtMost(nowMs)
        val clampedStart = rawStart
            .coerceAtMost(clampedEnd)
            .coerceAtLeast(clampedEnd - MAX_QUERY_WINDOW_MS)
        // start == end（startTime > now 被钳到 end）会让 IntervalRecord 抛异常、
        // FORCE_INJECT 静默回退空响应。保证至少 1 秒窗口。
        val safeStart = if (clampedStart >= clampedEnd) {
            (clampedEnd - 1_000L).coerceAtLeast(0L)
        } else {
            clampedStart
        }
        return safeStart to clampedEnd
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun replaceResponseRecords(
        original: ReadRecordsResponse<*>,
        newRecords: List<HeartRateRecord>,
    ): ReadRecordsResponse<*> {
        val currentList = original.records
        if (currentList is MutableList<*>) {
            try {
                @Suppress("UNCHECKED_CAST")
                val mutable = currentList as MutableList<Any?>
                mutable.clear()
                mutable.addAll(newRecords)
                return original
            } catch (_: UnsupportedOperationException) {
            }
        }

        try {
            val ctor = ReadRecordsResponse::class.java.getDeclaredConstructor(
                List::class.java,
                Long::class.javaPrimitiveType,
            )
            ctor.isAccessible = true
            return ctor.newInstance(newRecords, original.nextPageToken)
        } catch (t: Throwable) {
            Log.w(TAG, "ReadRecordsResponse ctor reflection fallback to mRecords field: " + t.message)
        }

        return try {
            val field = ReadRecordsResponse::class.java.getDeclaredField("mRecords")
            field.isAccessible = true
            field.set(original, newRecords)
            original
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to replace mRecords on ReadRecordsResponse", t)
            original
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun isHeartRateAggregateRequest(request: AggregateRecordsRequest<*>): Boolean {
        val types = request.aggregationTypes
        return types.contains(HeartRateRecord.BPM_AVG) ||
            types.contains(HeartRateRecord.BPM_MAX) ||
            types.contains(HeartRateRecord.BPM_MIN) ||
            types.contains(HeartRateRecord.HEART_MEASUREMENTS_COUNT)
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun processAggregateResponse(
        request: AggregateRecordsRequest<*>,
        response: AggregateRecordsResponse<*>,
    ): AggregateRecordsResponse<*> {
        val hrTypes: List<AggregationType<Long>> = listOf(
            HeartRateRecord.BPM_AVG,
            HeartRateRecord.BPM_MAX,
            HeartRateRecord.BPM_MIN,
            HeartRateRecord.HEART_MEASUREMENTS_COUNT,
        )
        @Suppress("UNCHECKED_CAST")
        val typedResponse = response as AggregateRecordsResponse<Long>
        val hasRealAggregate = hrTypes.any { typedResponse.get(it) != null }

        val action = HeartRateInterceptionPlanner.decideAction(
            strategyName = SensorHub.currentHeartRateStrategy,
            isRunning = SensorHub.isRunning,
            liveHeartRateBpm = SensorHub.currentHeartRateBpm,
            hasRealRecords = hasRealAggregate,
        )

        if (action != HeartRateInterceptionAction.REWRITE_EXISTING &&
            action != HeartRateInterceptionAction.INJECT_SYNTHETIC
        ) {
            Log.i(TAG, "aggregate(HeartRate) pass-through: action=$action")
            return response
        }

        val (startMs, endMs) = resolveTimeWindowMillis(request.timeRangeFilter)
        val historyBpms = SensorHub.historySamplesInWindow(startMs, endMs)
        val stats = HeartRateInterceptionPlanner.computeAggregateStats(
            historyBpms.ifEmpty { listOf(SensorHub.currentHeartRateBpm) },
        ) ?: return response

        val origins = if (hasRealAggregate) {
            hrTypes.flatMap { typedResponse.getDataOrigins(it) }.toSet().ifEmpty {
                setOf(DataOrigin.Builder().setPackageName(DEFAULT_ORIGIN_PACKAGE).build())
            }
        } else {
            val pkg = request.dataOriginsFilters.firstOrNull()?.packageName ?: DEFAULT_ORIGIN_PACKAGE
            setOf(DataOrigin.Builder().setPackageName(pkg).build())
        }

        val zoneOffset: ZoneOffset = ZoneId.systemDefault().rules.getOffset(Instant.ofEpochMilli(endMs))

        return try {
            val aggResultClass = Class.forName("android.health.connect.AggregateResult")
            val aggResultCtor = aggResultClass.getDeclaredConstructor(
                Any::class.java,
                ZoneOffset::class.java,
                Set::class.java,
            ).apply { isAccessible = true }

            val newMap = LinkedHashMap<Any, Any>()
            val resultsField = AggregateRecordsResponse::class.java.getDeclaredField("mAggregateResults")
                .apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            val existingMap = resultsField.get(response) as? Map<Any, Any>
            if (existingMap != null) {
                newMap.putAll(existingMap)
            }

            val requestedTypes = request.aggregationTypes
            if (requestedTypes.contains(HeartRateRecord.BPM_AVG)) {
                newMap[HeartRateRecord.BPM_AVG] = aggResultCtor.newInstance(stats.avgBpm, zoneOffset, origins)
            }
            if (requestedTypes.contains(HeartRateRecord.BPM_MIN)) {
                newMap[HeartRateRecord.BPM_MIN] = aggResultCtor.newInstance(stats.minBpm, zoneOffset, origins)
            }
            if (requestedTypes.contains(HeartRateRecord.BPM_MAX)) {
                newMap[HeartRateRecord.BPM_MAX] = aggResultCtor.newInstance(stats.maxBpm, zoneOffset, origins)
            }
            if (requestedTypes.contains(HeartRateRecord.HEART_MEASUREMENTS_COUNT)) {
                newMap[HeartRateRecord.HEART_MEASUREMENTS_COUNT] = aggResultCtor.newInstance(stats.count, zoneOffset, origins)
            }

            val updatedResponse = try {
                val ctor = AggregateRecordsResponse::class.java.getDeclaredConstructor(Map::class.java)
                    .apply { isAccessible = true }
                ctor.newInstance(newMap)
            } catch (_: Throwable) {
                resultsField.set(response, newMap)
                response
            }

            Log.i(
                TAG,
                "HeartRate aggregate INJECTED ($action): avg=${stats.avgBpm}, min=${stats.minBpm}, max=${stats.maxBpm}, count=${stats.count}, origins=${origins.map { it.packageName }}",
            )
            updatedResponse
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to rewrite AggregateRecordsResponse", t)
            response
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun summarizeRecords(records: List<HeartRateRecord>): Triple<Int, Long, Long> {
        var count = 0
        var minBpm = Long.MAX_VALUE
        var maxBpm = Long.MIN_VALUE
        for (rec in records) {
            for (s in rec.samples) {
                count++
                if (s.beatsPerMinute < minBpm) minBpm = s.beatsPerMinute
                if (s.beatsPerMinute > maxBpm) maxBpm = s.beatsPerMinute
            }
        }
        return if (count == 0) {
            Triple(0, 0L, 0L)
        } else {
            Triple(count, minBpm, maxBpm)
        }
    }
}
