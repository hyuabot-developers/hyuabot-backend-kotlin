package app.hyuabot.backend.auth

import app.hyuabot.backend.auth.domain.TokenResponse
import org.hamcrest.Matchers.notNullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.security.authentication.BadCredentialsException
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.util.UUID
import kotlin.random.Random

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class LoginThrottleTest {
    @MockitoBean
    private lateinit var authService: AuthService

    @Autowired
    private lateinit var mockMvc: MockMvc

    // Unique per test so counters left in Redis by earlier runs do not interfere.
    private fun randomPublicIp() = "203.0.113.${Random.nextInt(1, 255)}"

    private fun randomUser() = "throttle-${UUID.randomUUID()}"

    private fun login(
        username: String,
        clientIp: String?,
        proxyAddress: String = "10.42.0.1",
    ): ResultActions =
        mockMvc.perform(
            post("/api/v1/user/token")
                .with {
                    it.remoteAddr = proxyAddress
                    it
                }.apply { clientIp?.let { header("X-Real-IP", it) } }
                .contentType(MediaType.APPLICATION_FORM_URLENCODED_VALUE)
                .content("username=$username&password=secret"),
        )

    @Test
    @DisplayName("Blocks an IP after repeated failures for the same account")
    fun blocksAfterRepeatedFailures() {
        val username = randomUser()
        val ip = randomPublicIp()
        doThrow(BadCredentialsException("bad")).whenever(authService).login(any(), any())

        repeat(LoginAttemptLimiter.IP_ACCOUNT_LIMIT.toInt()) {
            login(username, ip).andExpect(status().isUnauthorized)
        }
        login(username, ip)
            .andExpect(status().isTooManyRequests)
            .andExpect(jsonPath("$.message").value("TOO_MANY_LOGIN_ATTEMPTS"))
            .andExpect(header().string("Retry-After", notNullValue()))

        // The same account from another IP is not locked out.
        login(username, "198.51.100.${Random.nextInt(1, 255)}").andExpect(status().isUnauthorized)
    }

    @Test
    @DisplayName("A successful login clears the failure count for that IP and account")
    fun successResetsCounter() {
        val username = randomUser()
        val ip = randomPublicIp()
        doThrow(BadCredentialsException("bad")).whenever(authService).login(any(), any())
        repeat(LoginAttemptLimiter.IP_ACCOUNT_LIMIT.toInt() - 1) {
            login(username, ip).andExpect(status().isUnauthorized)
        }

        doReturn(TokenResponse(accessToken = "access", refreshToken = "refresh")).whenever(authService).login(any(), any())
        login(username, ip).andExpect(status().isCreated)

        doThrow(BadCredentialsException("bad")).whenever(authService).login(any(), any())
        repeat(LoginAttemptLimiter.IP_ACCOUNT_LIMIT.toInt()) {
            login(username, ip).andExpect(status().isUnauthorized)
        }
    }

    @Test
    @DisplayName("Requests without a public client IP are not limited per IP")
    fun unknownClientIsNotLimitedPerIp() {
        val username = randomUser()
        doThrow(BadCredentialsException("bad")).whenever(authService).login(any(), any())

        repeat(LoginAttemptLimiter.IP_ACCOUNT_LIMIT.toInt() + 2) {
            login(username, clientIp = null).andExpect(status().isUnauthorized)
        }
    }
}
