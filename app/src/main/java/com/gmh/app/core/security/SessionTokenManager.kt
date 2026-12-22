package com.gmh.app.core.security

import android.util.Base64
import java.security.SecureRandom

object SessionTokenManager {
    private val secureRandom = SecureRandom()

    @Volatile
    private var activeBridgeToken: String? = null

    fun rotateToken(): String {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        val token = Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
        activeBridgeToken = token
        return token
    }

    fun currentToken(): String? = activeBridgeToken

    fun clear() {
        activeBridgeToken = null
    }
}
