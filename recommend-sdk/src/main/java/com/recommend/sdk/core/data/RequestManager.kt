package com.recommend.sdk.core.data

import com.recommend.sdk.core.data.exception.NoConnectionException
import com.recommend.sdk.core.data.exception.RawApiErrorResponseException
import com.recommend.sdk.core.data.exception.WrongApiResponseException
import com.recommend.sdk.core.data.util.ApiHelper
import com.recommend.sdk.core.util.RecommendLogger
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.io.IOException
import java.util.ArrayDeque

class RequestManager(private val logger: RecommendLogger, private val apiHelper: ApiHelper) {
    private val queueLock = Any()
    private val taskQueue = ArrayDeque<RequestTask<*>>()
    private var isQueueProcessing = false

    fun <T> executeRequest(requestTask: RequestTask<T>) {
        if (!requestTask.inTurn) {
            startRequest(requestTask)
            return
        }

        val shouldStart = synchronized(queueLock) {
            taskQueue.addLast(requestTask)
            if (isQueueProcessing) {
                false
            } else {
                isQueueProcessing = true
                true
            }
        }
        if (shouldStart) processNextTask()
    }

    private fun processNextTask() {
        while (true) {
            val task = synchronized(queueLock) {
                taskQueue.pollFirst().also { if (it == null) isQueueProcessing = false }
            } ?: return

            // An offline request fails synchronously. Continue without growing the call stack.
            if (startRequest(task)) return
        }
    }

    private fun <T> startRequest(task: RequestTask<T>): Boolean {
        try {
            if (!apiHelper.isInternetAvailable()) {
                notifyListener { reportFailure(task, NoConnectionException()) }
                return false
            }

            logger.logRawRequest(task)
            task.call.enqueue(object : Callback<T> {
                override fun onResponse(call: Call<T>, response: Response<T>) {
                    complete(task) {
                        if (response.isSuccessful) {
                            response.body()?.let(logger::logResponse)
                            task.dataListener?.successCallback?.invoke(response.body(), task)
                        } else {
                            task.dataListener?.errorCallback?.invoke(responseError(response), task)
                        }
                    }
                }

                override fun onFailure(call: Call<T>, error: Throwable) {
                    complete(task) { reportFailure(task, error) }
                }
            })
            return true
        } catch (error: Exception) {
            notifyListener { reportFailure(task, error) }
            return false
        }
    }

    private fun responseError(response: Response<*>): Throwable {
        val errorBody = try {
            response.errorBody()?.use { it.string() }
        } catch (error: IOException) {
            return error
        }
        logger.logResponse(errorBody.orEmpty())
        return errorBody?.let(::RawApiErrorResponseException) ?: WrongApiResponseException("")
    }

    private fun complete(task: RequestTask<*>, notify: () -> Unit) {
        try {
            notifyListener(notify)
        } finally {
            if (task.inTurn) processNextTask()
        }
    }

    private fun notifyListener(notify: () -> Unit) {
        try {
            notify()
        } catch (error: Throwable) {
            logger.logException(error)
        }
    }

    private fun <T> reportFailure(task: RequestTask<T>, error: Throwable) {
        logger.logRequestException(error)
        task.dataListener?.errorCallback?.invoke(error, task)
    }
}
