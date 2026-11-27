package org.foodbridge.app

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.foodbridge.app.core.network.ApiErrorParser
import org.foodbridge.app.core.network.ApiResult
import org.foodbridge.app.core.network.safeApiCall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.net.ConnectException
import java.net.SocketTimeoutException

class ApiResultTest {

    @Test
    fun parseFastApiStringDetail() {
        val json = """{"detail":"Requested 15.0 exceeds remaining 0.0"}"""
        val msg = ApiErrorParser.parseFastApiError(409, json, "Conflict")
        assertEquals("Requested 15.0 exceeds remaining 0.0", msg)
    }

    @Test
    fun parseFastApiValidationArrayDetail() {
        val json = """{"detail":[{"loc":["body","claimed_quantity"],"msg":"Input should be greater than 0","type":"greater_than"}]}"""
        val msg = ApiErrorParser.parseFastApiError(422, json, "Unprocessable Entity")
        assertEquals("claimed_quantity: Input should be greater than 0", msg)
    }

    @Test
    fun parseMalformedErrorFallsBackToStatus() {
        val msg = ApiErrorParser.parseFastApiError(500, "not-json", "Internal Server Error")
        assertEquals("Request failed (500): Internal Server Error", msg)
    }

    @Test
    fun safeApiCallHandlesSuccessHttpErrorAndNetworkError() = runBlocking {
        val successResult = safeApiCall {
            Response.success("ok")
        }
        assertTrue(successResult is ApiResult.Success)
        assertEquals("ok", successResult.getOrNull())

        var unauthorizedCalled = false
        val httpError = safeApiCall(onUnauthorized = { unauthorizedCalled = true }) {
            Response.error<String>(
                401,
                """{"detail":"Invalid phone or password."}""".toResponseBody("application/json".toMediaType())
            )
        }
        assertTrue(unauthorizedCalled)
        assertTrue(httpError is ApiResult.HttpError)
        assertEquals(401, (httpError as ApiResult.HttpError).code)
        assertEquals("Invalid phone or password.", httpError.detail)

        val timeoutError = safeApiCall<String> {
            throw SocketTimeoutException("timeout")
        }
        assertTrue(timeoutError is ApiResult.NetworkError)
        assertTrue(timeoutError.errorMessageOrNull()!!.contains("timed out"))

        val connectError = safeApiCall<String> {
            throw ConnectException("Connection refused")
        }
        assertTrue(connectError is ApiResult.NetworkError)
        assertTrue(connectError.errorMessageOrNull()!!.contains("Unable to reach FoodBridge server"))
    }
}
