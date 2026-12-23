package ua.edu.mobile.smartlife.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import retrofit2.HttpException
import ua.edu.mobile.smartlife.data.auth.Session
import ua.edu.mobile.smartlife.data.auth.SessionStorage
import ua.edu.mobile.smartlife.data.remote.AuthApi
import ua.edu.mobile.smartlife.data.remote.LoginRequest
import ua.edu.mobile.smartlife.data.remote.RefreshRequest
import ua.edu.mobile.smartlife.data.remote.RegisterRequest
import ua.edu.mobile.smartlife.data.remote.UserDto

/** Помилка, яку можна показати користувачу без змін. */
class AuthException(message: String) : Exception(message)

class AuthRepository(
    private val api: AuthApi,
    private val sessionStorage: SessionStorage
) {
    /** Тимчасова сесія в пам'яті (коли «Запам'ятати мене» вимкнено). */
    private val inMemorySession = MutableStateFlow<Session?>(null)

    val session: Flow<Session?> = combine(inMemorySession, sessionStorage.session) { temporary, saved ->
        temporary ?: saved
    }

    val isLoggedIn: Flow<Boolean> = session.map { it != null }

    /**
     * Вхід: надсилаємо логін і пароль, отримуємо токени.
     * Якщо [rememberMe] == true — зберігаємо сесію в DataStore (зашифровано).
     * Якщо false — тримаємо сесію лише в пам'яті, тож при закритті застосунку вона очиститься.
     */
    suspend fun login(username: String, password: String, rememberMe: Boolean = true): Session {
        val response = try {
            api.login(LoginRequest(username.trim(), password))
        } catch (e: HttpException) {
            // DummyJSON повертає 400 для неправильних облікових даних
            if (e.code() == 400 || e.code() == 401) throw AuthException("Неправильний логін або пароль")
            throw e
        }
        val session = Session(
            userId = response.id,
            username = response.username,
            fullName = "${response.firstName} ${response.lastName}".trim(),
            email = response.email,
            accessToken = response.accessToken,
            refreshToken = response.refreshToken
        )
        if (rememberMe) {
            inMemorySession.value = null
            sessionStorage.save(session)
        } else {
            sessionStorage.clear()
            inMemorySession.value = session
        }
        return session
    }

    suspend fun register(
        firstName: String,
        lastName: String,
        username: String,
        email: String,
        password: String
    ): UserDto = api.register(RegisterRequest(firstName, lastName, username, email, password))

    /**
     * Профіль з сервера. Якщо accessToken прострочений (401),
     * пробуємо один раз оновити його через refreshToken і повторити запит.
     */
    suspend fun fetchProfile(): UserDto {
        val current = session.first() ?: throw AuthException("Сесію не знайдено")
        return try {
            api.me(bearer(current.accessToken))
        } catch (e: HttpException) {
            if (e.code() != 401) throw e
            val tokens = try {
                api.refresh(RefreshRequest(current.refreshToken))
            } catch (refreshError: HttpException) {
                logout() // refreshToken теж недійсний — потрібно увійти знову
                throw AuthException("Сесія завершилася. Увійдіть знову")
            }
            if (inMemorySession.value != null) {
                inMemorySession.value = current.copy(
                    accessToken = tokens.accessToken,
                    refreshToken = tokens.refreshToken
                )
            } else {
                sessionStorage.updateTokens(tokens.accessToken, tokens.refreshToken)
            }
            api.me(bearer(tokens.accessToken))
        }
    }

    /** Очищає тимчасову сесію, якщо користувач увійшов із вимкненим «Запам'ятати мене». */
    fun clearTransientSession() {
        inMemorySession.value = null
    }

    suspend fun logout() {
        inMemorySession.value = null
        sessionStorage.clear()
    }

    private fun bearer(token: String) = "Bearer $token"
}
