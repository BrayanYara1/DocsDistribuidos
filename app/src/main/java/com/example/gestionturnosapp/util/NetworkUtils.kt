package com.example.gestionturnosapp.util

import com.google.gson.Gson
import retrofit2.Response
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NetworkUtils @Inject constructor(
    private val gson: Gson,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context
) {

    fun parseError(response: Response<*>): String {
        return try {
            val code = response.code()
            val errorBody = response.errorBody()?.string()
            
            if (!errorBody.isNullOrEmpty()) {
                if (errorBody.trim().startsWith("{")) {
                    val map = gson.fromJson(errorBody, Map::class.java)
                    (map["mensaje"] as? String) 
                        ?: (map["message"] as? String) 
                        ?: (map["error"] as? String) 
                        ?: "Error $code"
                } else {
                    errorBody.take(100).ifEmpty { response.message().ifEmpty { "Error $code" } }
                }
            } else {
                if (code == 503) {
                    return context.getString(com.example.gestionturnosapp.R.string.msg_server_unavailable)
                }
                "Error $code: ${response.message()}"
            }
        } catch (_: Exception) {
            "Error ${response.code()}"
        }
    }

    fun isSessionExpired(response: Response<*>): Boolean {
        return response.code() == 401 || response.code() == 403
    }
}
