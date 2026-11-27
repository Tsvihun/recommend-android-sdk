package com.recommend.sdk

import android.util.Log
import com.google.gson.JsonParser
import com.recommend.sdk.core.data.RequestTask
import com.recommend.sdk.core.util.JsonHelper
import com.recommend.sdk.core.util.LoggingBehavior
import com.recommend.sdk.core.util.RecommendLogger
import com.recommend.sdk.device.data.api.ApiDeviceService
import com.recommend.sdk.device.data.api.request.DeviceActivityRequest
import com.recommend.sdk.device.data.model.activity.data.DeviceTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

@RunWith(RobolectricTestRunner::class)
class RecommendActivityLogTest {
    @Test
    fun `activity result includes the formatted payload only when activity logs are enabled`() {
        val service = Retrofit.Builder()
            .baseUrl("https://example.com/")
            .addConverterFactory(GsonConverterFactory.create(JsonHelper.getGson()))
            .build()
            .create(ApiDeviceService::class.java)
        val request = DeviceActivityRequest(
            customerIdHash = "customer-hash",
            store = null,
            currency = "GBP",
            environment = null,
            priceList = null,
            deviceTime = DeviceTime(DeviceTime.DeviceTimeZone("UTC", 0), "2026-11-27"),
            eventTime = 1L,
            metrics = null,
            activity = listOf(DeviceActivityRequest.ActivityRequest("custom_event", mapOf("event" to "select_quick_add"))),
            eventData = mapOf("value" to 24.25, "dimension9" to "24.25")
        )
        val task = RequestTask(service.trackActivity("device-id", request))
        val logger = RecommendLogger()

        logger.logActivityResult(task, null)
        assertTrue(ShadowLog.getLogsForTag(RecommendLogger.LOG_TAG).isEmpty())

        logger.addLoggingBehavior(LoggingBehavior.DEVICE_ACTIVITY)
        logger.logActivityResult(task, null)
        logger.logActivityResult(task, "offline")
        val logs = ShadowLog.getLogsForTag(RecommendLogger.LOG_TAG)
        assertEquals(listOf(Log.DEBUG, Log.WARN), logs.map { it.type })
        assertTrue(logs[0].msg.startsWith("Event logged. payload={\n"))
        assertTrue(logs[1].msg.startsWith("Event failed. error=offline payload={\n"))

        val payload = JsonParser.parseString(logs[0].msg.substringAfter("payload=")).asJsonObject
        assertFalse(payload.has("customer_id_hash"))
        assertEquals("custom_event", payload["activity"].asJsonArray.single().asJsonObject["type"].asString)
        val eventData = payload["event_data"].asJsonObject
        assertTrue(eventData["value"].asJsonPrimitive.isNumber)
        assertEquals(24.25, eventData["value"].asDouble, 0.0)
        assertTrue(eventData["dimension9"].asJsonPrimitive.isString)
    }
}
