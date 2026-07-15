package com.womensafety.eps.repository

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import com.womensafety.eps.BuildConfig
import com.womensafety.eps.data.remote.AuthApiService
import com.womensafety.eps.data.remote.AuthRequest
import com.womensafety.eps.data.remote.AuthResponse
import com.womensafety.eps.data.remote.UserInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Repository for user authentication
 * Handles login, register, logout, and session management
 */
class AuthRepository(
    private val context: Context,
    private val authApiService: AuthApiService? = null
) {
    companion object {
        private const val LOCAL_USER_PREFIX = "local_user_"
        private const val LOCAL_ID_PREFIX = "local_uid_"
        private const val HOME_AREA_PREFIX = "home_area_"
    }

    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences("women_safety_prefs", Context.MODE_PRIVATE)
    }

    private val _authState = MutableStateFlow<AuthState>(AuthState.NotAuthenticated)
    val authState: Flow<AuthState> = _authState.asStateFlow()

    private var currentUser: UserInfo? = null

    init {
        // Check for existing session on init
        val token = getToken()
        if (token != null) {
            _authState.value = AuthState.Authenticated(token, prefs.getString("username", "") ?: "")
        }
    }

    /**
     * Register a new user
     */
    suspend fun register(username: String, password: String, area: String? = null): Result<AuthResponse> {
        if (BuildConfig.STANDALONE_MODE) {
            return registerLocal(username, password, area)
        }
        val service = authApiService ?: return registerLocal(username, password, area)

        return try {
            val response = service.register(AuthRequest(username, password))
            if (response.isSuccessful && response.body() != null) {
                val authResponse = response.body()!!
                saveToken(authResponse.token, authResponse.username)
                savePreferredArea(authResponse.username, area)
                _authState.value = AuthState.Authenticated(authResponse.token, authResponse.username)
                Result.success(authResponse)
            } else {
                registerLocal(username, password, area)
            }
        } catch (e: Exception) {
            registerLocal(username, password, area)
        }
    }

    /**
     * Login existing user
     */
    suspend fun login(username: String, password: String): Result<AuthResponse> {
        if (BuildConfig.STANDALONE_MODE) {
            return loginLocal(username, password)
        }
        val service = authApiService ?: return loginLocal(username, password)

        return try {
            val response = service.login(AuthRequest(username, password))
            if (response.isSuccessful && response.body() != null) {
                val authResponse = response.body()!!
                saveToken(authResponse.token, authResponse.username)
                _authState.value = AuthState.Authenticated(authResponse.token, authResponse.username)
                Result.success(authResponse)
            } else {
                loginLocal(username, password)
            }
        } catch (e: Exception) {
            loginLocal(username, password)
        }
    }

    /**
     * Logout current user
     */
    suspend fun logout() {
        if (BuildConfig.STANDALONE_MODE) {
            clearToken()
            _authState.value = AuthState.NotAuthenticated
            return
        }

        try {
            val token = getToken()
            val service = authApiService
            if (token != null && service != null) {
                service.logout("Bearer $token")
            }
        } catch (e: Exception) {
            // Ignore errors during logout
        } finally {
            clearToken()
            _authState.value = AuthState.NotAuthenticated
        }
    }

    /**
     * Get current user info
     */
    suspend fun getCurrentUser(): Result<UserInfo> {
        if (BuildConfig.STANDALONE_MODE) {
            return getCurrentUserLocal()
        }
        val service = authApiService ?: return getCurrentUserLocal()

        return try {
            val token = getToken()
            if (token == null) {
                return Result.failure(Exception("Not authenticated"))
            }

            val response = service.getCurrentUser("Bearer $token")
            if (response.isSuccessful && response.body() != null) {
                val userInfo = response.body()!!
                currentUser = userInfo
                Result.success(userInfo)
            } else {
                // Token expired or invalid
                clearToken()
                _authState.value = AuthState.NotAuthenticated
                Result.failure(Exception("Authentication expired"))
            }
        } catch (e: Exception) {
            getCurrentUserLocal()
        }
    }

    /**
     * Check if user is authenticated
     */
    fun isAuthenticated(): Boolean {
        return _authState.value is AuthState.Authenticated
    }

    /**
     * Get current username
     */
    fun getCurrentUsername(): String? {
        return prefs.getString("username", null)
    }

    fun getPreferredArea(): String? {
        val username = getCurrentUsername()?.trim().orEmpty()
        if (username.isBlank()) return null
        return prefs.getString(profileAreaKey(username), null)?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun saveToken(token: String, username: String) {
        prefs.edit().apply {
            putString("auth_token", token)
            putString("username", username)
            apply()
        }
    }

    private fun savePreferredArea(username: String, area: String?) {
        val cleanedArea = area?.trim().orEmpty()
        if (cleanedArea.isBlank()) return

        prefs.edit().putString(profileAreaKey(username), cleanedArea).apply()
    }

    private fun getToken(): String? {
        return prefs.getString("auth_token", null)
    }

    private fun clearToken() {
        prefs.edit().apply {
            remove("auth_token")
            remove("username")
            apply()
        }
    }

    private fun registerLocal(usernameInput: String, password: String, area: String? = null): Result<AuthResponse> {
        val username = usernameInput.trim().lowercase()
        if (username.length < 3) {
            return Result.failure(Exception("Username must be at least 3 characters"))
        }
        if (password.length < 6) {
            return Result.failure(Exception("Password must be at least 6 characters"))
        }

        val existingHash = prefs.getString(passwordKey(username), null)
        if (!existingHash.isNullOrBlank()) {
            return Result.failure(Exception("Username already exists on this device"))
        }

        val userId = nextLocalUserId()
        prefs.edit().apply {
            putString(passwordKey(username), hashPassword(password))
            putInt(userIdKey(username), userId)
            apply()
        }
        savePreferredArea(username, area)

        val token = createLocalToken(username)
        saveToken(token, username)
        currentUser = UserInfo(userId, username)
        _authState.value = AuthState.Authenticated(token, username)

        return Result.success(AuthResponse(token = token, username = username))
    }

    private fun loginLocal(usernameInput: String, password: String): Result<AuthResponse> {
        val username = usernameInput.trim().lowercase()
        val stored = prefs.getString(passwordKey(username), null)
            ?: return Result.failure(Exception("Account not found on this device"))

        if (!verifyPassword(password, stored)) {
            return Result.failure(Exception("Invalid username or password"))
        }

        val token = createLocalToken(username)
        saveToken(token, username)
        val userId = prefs.getInt(userIdKey(username), 1)
        currentUser = UserInfo(userId, username)
        _authState.value = AuthState.Authenticated(token, username)

        return Result.success(AuthResponse(token = token, username = username))
    }

    private fun getCurrentUserLocal(): Result<UserInfo> {
        val username = getCurrentUsername()?.trim()?.lowercase()
            ?: return Result.failure(Exception("Not authenticated"))

        val userId = prefs.getInt(userIdKey(username), -1)
        if (userId <= 0) {
            clearToken()
            _authState.value = AuthState.NotAuthenticated
            return Result.failure(Exception("Authentication expired"))
        }

        val userInfo = UserInfo(id = userId, username = username)
        currentUser = userInfo
        return Result.success(userInfo)
    }

    private fun nextLocalUserId(): Int {
        val next = prefs.getInt("local_next_user_id", 1)
        prefs.edit().putInt("local_next_user_id", next + 1).apply()
        return next
    }

    private fun passwordKey(username: String): String = "$LOCAL_USER_PREFIX$username"

    private fun userIdKey(username: String): String = "$LOCAL_ID_PREFIX$username"

    private fun profileAreaKey(username: String): String = "$HOME_AREA_PREFIX$username"

    private fun createLocalToken(username: String): String =
        "local_${username}_${System.currentTimeMillis()}"

    private fun hashPassword(password: String): String {
        val saltBytes = ByteArray(16)
        SecureRandom().nextBytes(saltBytes)
        val salt = Base64.encodeToString(saltBytes, Base64.NO_WRAP)
        val digest = MessageDigest.getInstance("SHA-256")
            .digest((salt + password).toByteArray())
        val hash = Base64.encodeToString(digest, Base64.NO_WRAP)
        return "$salt:$hash"
    }

    private fun verifyPassword(password: String, stored: String): Boolean {
        val parts = stored.split(':')
        if (parts.size != 2) return false
        val salt = parts[0]
        val expectedHash = parts[1]
        val digest = MessageDigest.getInstance("SHA-256")
            .digest((salt + password).toByteArray())
        val actualHash = Base64.encodeToString(digest, Base64.NO_WRAP)
        return expectedHash == actualHash
    }
}

/**
 * Authentication state sealed class
 */
sealed class AuthState {
    object NotAuthenticated : AuthState()
    data class Authenticated(val token: String, val username: String) : AuthState()
}
