package com.recommend.sdk

import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import com.recommend.sdk.device.data.api.request.DeviceActivityRequest
import com.recommend.sdk.device.data.model.activity.data.DeviceTime
import org.junit.Test

class DeviceActivityRequestSerializationTest {

    @Test
    fun serializesEventDataAtTopLevel() {
        val request = DeviceActivityRequest(
            customerIdHash = null,
            store = "uk",
            currency = "GBP",
            environment = "stage",
            priceList = null,
            deviceTime = DeviceTime(DeviceTime.DeviceTimeZone("UTC", 0), "2026-08-06"),
            eventTime = 1,
            metrics = null,
            activity = listOf(DeviceActivityRequest.ActivityRequest("list_view")),
            eventData = mapOf("page_number" to 2)
        )

        val json = Gson().toJsonTree(request).asJsonObject

        assertThat(json["event_data"].asJsonObject["page_number"].asInt).isEqualTo(2)
        assertThat(json["activity"].asJsonArray[0].asJsonObject["type"].asString)
            .isEqualTo("list_view")
    }

    @Test
    fun omitsEventDataForExistingCalls() {
        val request = DeviceActivityRequest(
            customerIdHash = null,
            store = "uk",
            currency = "GBP",
            environment = "stage",
            priceList = null,
            deviceTime = DeviceTime(DeviceTime.DeviceTimeZone("UTC", 0), "2026-08-06"),
            eventTime = 1,
            metrics = null,
            activity = listOf(DeviceActivityRequest.ActivityRequest("add_to_wishlist"))
        )

        val json = Gson().toJsonTree(request).asJsonObject

        assertThat(json.has("event_data")).isFalse()
    }
}
