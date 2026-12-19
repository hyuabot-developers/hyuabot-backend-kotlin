package app.hyuabot.backend.appauth

import io.micrometer.core.instrument.MeterRegistry
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper

/** Wiring through the real security chain, filters and JSON mapping. */
@SpringBootTest(properties = ["app-auth.token-secret=dGVzdC1hcHAtdG9rZW4tc2VjcmV0LWZvci11bml0LXRlc3Rz"])
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AppAuthIntegrationTest {
    @MockitoBean
    private lateinit var appCheckVerifier: AppCheckVerifier

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Autowired
    private lateinit var meterRegistry: MeterRegistry

    private fun validTokenRequests() =
        meterRegistry
            .find(AppTokenObservationFilter.METRIC)
            .tags("state", "valid", "route", "graphql", "platform", "android")
            .counters()
            .sumOf { it.count() }

    @Test
    @DisplayName("A session token from /api/v1/app/session is recognized on later requests")
    fun sessionTokenIsObserved() {
        whenever(appCheckVerifier.verify(any())).thenReturn(AppCheckVerification.Valid("1:438264891857:android:bdb865749a9b0577fa38f0"))
        val session =
            mockMvc
                .perform(
                    post("/api/v1/app/session")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""{"appCheckToken":"limited-use-token","installationId":"11111111-1111-1111-1111-111111111111"}"""),
                ).andExpect(status().isOk)
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andReturn()
        val token = objectMapper.readTree(session.response.contentAsString).get("token").asString()
        val before = validTokenRequests()

        mockMvc
            .perform(
                post("/graphql")
                    .header("Authorization", "Bearer $token")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"query":"{ __typename }"}"""),
            ).andExpect(status().isOk)

        assertTrue(validTokenRequests() > before)
    }

    @Test
    @DisplayName("An app token does not grant access to admin endpoints")
    fun appTokenIsNotAnAdminCredential() {
        whenever(appCheckVerifier.verify(any())).thenReturn(AppCheckVerification.Valid("1:438264891857:ios:d120256a5c9cf7f8fa38f0"))
        val session =
            mockMvc
                .perform(
                    post("/api/v1/app/session")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""{"appCheckToken":"limited-use-token","installationId":"11111111-1111-1111-1111-111111111111"}"""),
                ).andReturn()
        val token = objectMapper.readTree(session.response.contentAsString).get("token").asString()

        mockMvc.perform(get("/api/v1/user/profile").header("Authorization", "Bearer $token")).andExpect(status().isUnauthorized)
    }

    @Test
    @DisplayName("The app config endpoint is public and returns the update policy")
    fun appConfig() {
        mockMvc
            .perform(get("/api/v1/app/config"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.android.minimumVersion").value("00.00.00"))
            .andExpect(jsonPath("$.android.updateUrl").value("https://play.google.com/store/apps/details?id=app.kobuggi.hyuabot"))
            .andExpect(jsonPath("$.ios.latestVersion").value("00.00.00"))
    }
}
