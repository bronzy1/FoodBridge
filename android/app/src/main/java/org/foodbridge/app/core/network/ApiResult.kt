package org.foodbridge.app.core.network

import com.google.gson.Gson
import com.google.gson.JsonElement
import kotlinx.coroutines.CancellationException
import retrofit2.Response
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

sealed class ApiResult<out T> {
    data class Success<T>(val data: T) : ApiResult<T>()

    data class HttpError(
        val code: Int,
        val detail: String
    ) : ApiResult<Nothing>()

    data class NetworkError(
        val throwable: Throwable,
        val message: String
    ) : ApiResult<Nothing>()

    val isSuccess: Boolean get() = this is Success

    fun getOrNull(): T? = (this as? Success)?.data

    fun errorMessageOrNull(): String? = when (this) {
        is Success -> null
        is HttpError -> detail
        is NetworkError -> message
    }
}

object ApiErrorParser {
    private val gson = Gson()

    fun parseFastApiError(
        code: Int,
        rawErrorBody: String?,
        httpMessage: String? = null
    ): String {
        if (!rawErrorBody.isNullOrBlank()) {
            try {
                val root = gson.fromJson(rawErrorBody, JsonElement::class.java)
                if (root != null && root.isJsonObject) {
                    val obj = root.asJsonObject
                    val detailEl = obj.get("detail")
                    if (detailEl != null && !detailEl.isJsonNull) {
                        if (detailEl.isJsonPrimitive) {
                            val text = detailEl.asString.trim()
                            if (text.isNotEmpty()) return text
                        } else if (detailEl.isJsonArray) {
                            val messages = detailEl.asJsonArray.mapNotNull { item: JsonElement ->
                                if (item.isJsonObject) {
                                    val itemObj = item.asJsonObject
                                    val msg = itemObj.get("msg")?.asString
                                    val locArr = itemObj.getAsJsonArray("loc")
                                    val field = if (locArr != null && locArr.size() > 0) {
                                        locArr.get(locArr.size() - 1).asString
                                    } else null
                                    when {
                                        !field.isNullOrBlank() && !msg.isNullOrBlank() -> "$field: $msg"
                                        !msg.isNullOrBlank() -> msg
                                        else -> null
                                    }
                                } else null
                            }
                            if (messages.isNotEmpty()) return messages.joinToString("; ")
                        }
                    }
                    val messageEl = obj.get("message")
                    if (messageEl != null && messageEl.isJsonPrimitive) {
                        val text = messageEl.asString.trim()
                        if (text.isNotEmpty()) return text
                    }
                }
            } catch (_: Exception) {
                // Fall back to raw text or status code message below
            }
        }
        val fallback = httpMessage?.trim().orEmpty()
        return if (fallback.isNotEmpty()) {
            "Request failed ($code): $fallback"
        } else {
            "Request failed with HTTP $code"
        }
    }

    fun formatNetworkException(throwable: Throwable): String {
        return when (throwable) {
            is SocketTimeoutException -> "Server connection timed out. Please check your network or server URL."
            is ConnectException, is UnknownHostException -> "Unable to reach FoodBridge server. Please verify the server is running."
            is IOException -> "Network error: ${throwable.localizedMessage ?: "connection interrupted"}"
            else -> throwable.localizedMessage ?: "Unexpected error communicating with server."
        }
    }
}

suspend fun <T> safeApiCall(
    onUnauthorized: (() -> Unit)? = null,
    call: suspend () -> Response<T>
): ApiResult<T> {
    return try {
        val response = call()
        if (response.isSuccessful) {
            val body = response.body()
            if (body != null) {
                ApiResult.Success(body)
            } else {
                ApiResult.HttpError(
                    code = response.code(),
                    detail = "Empty response body from server."
                )
            }
        } else {
            val rawError = try {
                response.errorBody()?.string()
            } catch (_: Exception) {
                null
            }
            if (response.code() == 401) {
                onUnauthorized?.invoke()
            }
            val detail = ApiErrorParser.parseFastApiError(
                code = response.code(),
                rawErrorBody = rawError,
                httpMessage = response.message()
            )
            ApiResult.HttpError(code = response.code(), detail = detail)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ApiResult.NetworkError(
            throwable = e,
            message = ApiErrorParser.formatNetworkException(e)
        )
    }
}
