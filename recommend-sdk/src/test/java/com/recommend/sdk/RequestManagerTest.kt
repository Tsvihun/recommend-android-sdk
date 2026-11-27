package com.recommend.sdk

import androidx.test.core.app.ApplicationProvider
import com.recommend.sdk.core.data.RequestManager
import com.recommend.sdk.core.data.RequestTask
import com.recommend.sdk.core.data.listener.DataListener
import com.recommend.sdk.core.data.util.ApiHelper
import com.recommend.sdk.core.util.RecommendLogger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.lang.RuntimeException
import java.lang.Thread.sleep
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import retrofit2.Call
import retrofit2.Callback

@RunWith(RobolectricTestRunner::class)
class RequestManagerTest {
    private val requestManager = RequestManager(
        RecommendLogger(),
        ApiHelper(ApplicationProvider.getApplicationContext())
    )

    @Test
    fun `requests success one in queue`() {
        val testResponse = TestResponse(
            true,
            "check requests queue"
        )

        val future: CompletableFuture<String> = CompletableFuture()
        val task = RequestTask(
            TestCall(
                suspend {
                    sleep(100)
                    testResponse
                },
                testResponse
            ),
            DataListener(
                { response, _ ->
                    future.complete(response?.result)
                },
                { _, _ ->}
            )
        )

        requestManager.executeRequest(task)

        assertEquals(future.get(), testResponse.result)
    }

    @Test
    fun `requests failed one in queue`() {
        val testResponse = TestResponse(
            true,
            "check requests queue"
        )
        val errorMessage = "failed message"

        val future: CompletableFuture<String> = CompletableFuture()
        val task = RequestTask(
            TestCall(
                suspend {
                    sleep(100)
                    throw RuntimeException(errorMessage)
                    testResponse
                },
                testResponse
            ),
            DataListener(
                {_, _ ->},
                { error, _ ->
                    future.complete(error.message)
                }
            )
        )

        requestManager.executeRequest(task)

        assertEquals(future.get(), errorMessage)
    }

    @Test
    fun `requests error one in queue`() {
        val testResponse = TestResponse(
            true,
            "check requests queue"
        )
        val errorMessage = "error mssage"

        val future: CompletableFuture<String> = CompletableFuture()
        val task = RequestTask(
            TestCall(
                suspend {},
                testResponse,
                onError = suspend {
                    sleep(50)
                    RuntimeException(errorMessage)
                }
            ),
            DataListener(
                {_, _ ->},
                { response, _ ->
                    future.complete(response.message)
                }
            )
        )

        requestManager.executeRequest(task)

        assertEquals(future.get(), errorMessage)
    }

    @Test
    fun `a failed out of turn request cannot start a queued request`() {
        val response = TestResponse(true, "success")
        val firstStarted = CompletableFuture<Unit>()
        val allowFirstToFinish = CompletableFuture<Unit>()
        val failureReported = CompletableFuture<Throwable>()
        val nextCalled = CompletableFuture<TestResponse>()
        val failure = IllegalStateException("transport failed")

        val first = TestCall(
            {
                firstStarted.complete(Unit)
                allowFirstToFinish.get(5, TimeUnit.SECONDS)
                response
            },
            response
        )
        val queued = TestCall(
            {
                nextCalled.complete(response)
                response
            },
            response
        )
        val parallel = object : Call<TestResponse> by TestCall({ response }, response) {
            override fun enqueue(callback: Callback<TestResponse>) {
                callback.onFailure(this, failure)
            }
        }

        try {
            requestManager.executeRequest(RequestTask(first))
            firstStarted.get(5, TimeUnit.SECONDS)
            requestManager.executeRequest(RequestTask(queued))
            requestManager.executeRequest(RequestTask(
                parallel,
                DataListener({ _, _ -> }, { error, _ -> failureReported.complete(error) }),
                inTurn = false
            ))

            assertEquals(failure, failureReported.get(5, TimeUnit.SECONDS))
            assertFalse(queued.isExecuted)
        } finally {
            allowFirstToFinish.complete(Unit)
        }
        assertEquals(response, nextCalled.get(5, TimeUnit.SECONDS))
    }

    @Test
    fun `a throwing listener cannot leave queued requests blocked`() {
        val response = TestResponse(true, "success")
        val allowFirstToFinish = CompletableFuture<Unit>()
        val nextCompleted = CompletableFuture<TestResponse?>()

        val first = TestCall(
            {
                allowFirstToFinish.get(5, TimeUnit.SECONDS)
                response
            },
            response
        )
        val next = TestCall({ response }, response)
        try {
            requestManager.executeRequest(RequestTask(first, DataListener({ _, _ -> error("listener failed") })))
            requestManager.executeRequest(RequestTask(next, DataListener({ result, _ -> nextCompleted.complete(result) })))
        } finally {
            allowFirstToFinish.complete(Unit)
        }
        assertEquals(response, nextCompleted.get(5, TimeUnit.SECONDS))
    }

    @ExperimentalCoroutinesApi
    @Test
    fun `requests success many in queue`() {
        val testResponse1 = TestResponse(
            true,
            "check requests queue 1"
        )
        val testResponse2 = TestResponse(
            true,
            "check requests queue 2"
        )
        val testResponse3 = TestResponse(
            true,
            "check requests queue 3"
        )
        val testResponse4 = TestResponse(
            true,
            "check requests queue 4"
        )

        val result = mutableListOf<String>()

        val future1: CompletableFuture<String> = CompletableFuture()
        val task1 = RequestTask(
            TestCall(
                suspend {
                    sleep(50)
                    result.add(testResponse1.result)
                    testResponse1
                },
                testResponse1
            ),
            DataListener(
                { response, _ ->
                    future1.complete(response?.result)
                },
                {_, _ ->}
            )
        )
        val future2: CompletableFuture<String> = CompletableFuture()
        val task2 = RequestTask(
            TestCall(
                suspend {
                    sleep(200)
                    result.add(testResponse2.result)
                    testResponse2
                },
                testResponse2
            ),
            DataListener(
                { response, _ ->
                    future2.complete(response?.result)
                },
                {_, _ ->}
            )
        )
        val future3: CompletableFuture<String> = CompletableFuture()
        val task3 = RequestTask(
            TestCall(
                suspend {
                    sleep(150)
                    result.add(testResponse3.result)
                    testResponse3
                },
                testResponse3
            ),
            DataListener(
                { response, _ ->
                    future3.complete(response?.result)
                },
                {_, _ ->}
            )
        )
        val future4: CompletableFuture<String> = CompletableFuture()
        val task4 = RequestTask(
            TestCall(
                suspend {
                    sleep(100)
                    result.add(testResponse4.result)
                    testResponse4
                },
                testResponse4
            ),
            DataListener(
                { response, _ ->
                    future4.complete(response?.result)
                },
                {_, _ ->}
            )
        )

        requestManager.executeRequest(task1)
        requestManager.executeRequest(task2)
        requestManager.executeRequest(task3)
        requestManager.executeRequest(task4)
        future1.get()
        future2.get()
        future3.get()
        future4.get()

        assertArrayEquals(
            result.toTypedArray(),
            arrayOf(
                testResponse1.result,
                testResponse2.result,
                testResponse3.result,
                testResponse4.result
            )
        )
    }

    @ExperimentalCoroutinesApi
    @Test
    fun `requests success many async`() {
        val testResponse1 = TestResponse(
            true,
            "check requests queue 1"
        )
        val testResponse2 = TestResponse(
            true,
            "check requests queue 2"
        )
        val testResponse3 = TestResponse(
            true,
            "check requests queue 3"
        )
        val testResponse4 = TestResponse(
            true,
            "check requests queue 4"
        )

        val result = mutableListOf<String>()

        val future1: CompletableFuture<String> = CompletableFuture()
        val task1 = RequestTask(
            TestCall(
                suspend {
                    sleep(50)
                    result.add(testResponse1.result)
                    testResponse1
                },
                testResponse1
            ),
            DataListener(
                { response, _ ->
                    future1.complete(response?.result)
                },
                {_, _ ->}
            ),
            inTurn = false
        )
        val future2: CompletableFuture<String> = CompletableFuture()
        val task2 = RequestTask(
            TestCall(
                suspend {
                    sleep(200)
                    result.add(testResponse2.result)
                    testResponse2
                },
                testResponse2
            ),
            DataListener(
                { response, _ ->
                    future2.complete(response?.result)
                },
                {_, _ ->}
            ),
            inTurn = false
        )
        val future3: CompletableFuture<String> = CompletableFuture()
        val task3 = RequestTask(
            TestCall(
                suspend {
                    sleep(150)
                    result.add(testResponse3.result)
                    testResponse3
                },
                testResponse3
            ),
            DataListener(
                { response, _ ->
                    future3.complete(response?.result)
                },
                {_, _ ->}
            ),
            inTurn = false
        )
        val future4: CompletableFuture<String> = CompletableFuture()
        val task4 = RequestTask(
            TestCall(
                suspend {
                    sleep(100)
                    result.add(testResponse4.result)
                    testResponse4
                },
                testResponse4
            ),
            DataListener(
                { response, _ ->
                    future4.complete(response?.result)
                },
                {_, _ ->}
            ),
            inTurn = false
        )

        requestManager.executeRequest(task1)
        requestManager.executeRequest(task2)
        requestManager.executeRequest(task3)
        requestManager.executeRequest(task4)
        future1.get()
        future2.get()
        future3.get()
        future4.get()

        assertArrayEquals(
            result.toTypedArray(),
            arrayOf(
                testResponse1.result,
                testResponse4.result,
                testResponse3.result,
                testResponse2.result
            )
        )
    }

    @ExperimentalCoroutinesApi
    @Test
    fun `requests success many async and in queue`() {
        val testResponse1 = TestResponse(
            true,
            "check requests queue 1"
        )
        val testResponse2 = TestResponse(
            true,
            "check requests queue 2"
        )
        val testResponse3 = TestResponse(
            true,
            "check requests queue 3"
        )
        val testResponse4 = TestResponse(
            true,
            "check requests queue 4"
        )

        val result = mutableListOf<String>()

        val future1: CompletableFuture<String> = CompletableFuture()
        val task1 = RequestTask(
            TestCall(
                suspend {
                    sleep(50)
                    result.add(testResponse1.result)
                    testResponse1
                },
                testResponse1
            ),
            DataListener(
                { response, _ ->
                    future1.complete(response?.result)
                },
                {_, _ ->}
            )
        )
        val future2: CompletableFuture<String> = CompletableFuture()
        val task2 = RequestTask(
            TestCall(
                suspend {
                    sleep(200)
                    result.add(testResponse2.result)
                    testResponse2
                },
                testResponse2
            ),
            DataListener(
                { response, _ ->
                    future2.complete(response?.result)
                },
                {_, _ ->}
            ),
            inTurn = false
        )
        val future3: CompletableFuture<String> = CompletableFuture()
        val task3 = RequestTask(
            TestCall(
                suspend {
                    sleep(100)
                    result.add(testResponse3.result)
                    testResponse3
                },
                testResponse3
            ),
            DataListener(
                { response, _ ->
                    future3.complete(response?.result)
                },
                {_, _ ->}
            )
        )
        val future4: CompletableFuture<String> = CompletableFuture()
        val task4 = RequestTask(
            TestCall(
                suspend {
                    sleep(150)
                    result.add(testResponse4.result)
                    testResponse4
                },
                testResponse4
            ),
            DataListener(
                { response, _ ->
                    future4.complete(response?.result)
                },
                {_, _ ->}
            )
        )

        requestManager.executeRequest(task1)
        requestManager.executeRequest(task2)
        requestManager.executeRequest(task3)
        requestManager.executeRequest(task4)
        future1.get()
        future2.get()
        future3.get()
        future4.get()

        assertArrayEquals(
            result.toTypedArray(),
            arrayOf(
                testResponse1.result,
                testResponse3.result,
                testResponse2.result,
                testResponse4.result
            )
        )
    }
}
