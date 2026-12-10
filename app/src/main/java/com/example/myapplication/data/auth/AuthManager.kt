package com.example.myapplication.data.auth

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AuthSessionState(
    val isLoggedIn: Boolean = false,
    val username: String = ""
)

class AuthManager(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _session = MutableStateFlow(loadSession())
    val session: StateFlow<AuthSessionState> = _session.asStateFlow()

    private fun loadSession(): AuthSessionState {
        val loggedIn = prefs.getBoolean(KEY_LOGGED_IN, false)
        val user = prefs.getString(KEY_USERNAME, "") ?: ""
        return AuthSessionState(isLoggedIn = loggedIn, username = user)
    }

    fun authenticate(username: String, password: String, rememberMe: Boolean = true): Result<String> {
        val cleanUser = username.trim()
        val cleanPass = password.trim()
        if (cleanUser.isEmpty() || cleanPass.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please enter both username and password."))
        }
        val matchesBuiltIn = cleanUser.replace(" ", "").equals(DEFAULT_USERNAME, ignoreCase = true) &&
            cleanPass == DEFAULT_PASSWORD

        if (!matchesBuiltIn) {
            return Result.failure(IllegalArgumentException("Invalid username or password."))
        }

        if (rememberMe) {
            prefs.edit()
                .putBoolean(KEY_LOGGED_IN, true)
                .putString(KEY_USERNAME, DEFAULT_USERNAME)
                .apply()
        }
        _session.value = AuthSessionState(isLoggedIn = true, username = DEFAULT_USERNAME)
        return Result.success(DEFAULT_USERNAME)
    }

    fun logout() {
        prefs.edit()
            .putBoolean(KEY_LOGGED_IN, false)
            .remove(KEY_USERNAME)
            .apply()
        _session.value = AuthSessionState(isLoggedIn = false, username = "")
    }

    companion object {
        private const val PREFS_NAME = "sai_auth_prefs"
        private const val KEY_LOGGED_IN = "is_logged_in"
        private const val KEY_USERNAME = "logged_in_username"

        const val DEFAULT_USERNAME = "saiinfotech"
        const val DEFAULT_PASSWORD = "Samsung@123"
    }
}
