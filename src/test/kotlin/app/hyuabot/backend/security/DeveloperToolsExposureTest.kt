package app.hyuabot.backend.security

import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DeveloperToolsExposureTest {
    @Autowired
    private lateinit var mockMvc: MockMvc

    @Test
    @DisplayName("GraphiQL is disabled by default")
    fun graphiqlDisabled() {
        mockMvc.perform(get("/graphiql")).andExpect(status().isNotFound)
    }

    @Test
    @DisplayName("Swagger UI and OpenAPI docs are disabled by default")
    fun apiDocsDisabled() {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isNotFound)
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isNotFound)
    }

    @Test
    @DisplayName("GraphQL introspection is disabled by default")
    fun introspectionDisabled() {
        mockMvc
            .perform(
                post("/graphql")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"query":"{ __schema { queryType { name } } }"}"""),
            ).andExpect(status().isOk)
            .andExpect(jsonPath("$.errors").isNotEmpty)
            .andExpect(content().string(not(containsString("\"queryType\":{"))))
    }

    @Test
    @DisplayName("Regular GraphQL queries still work")
    fun regularQueryStillWorks() {
        mockMvc
            .perform(
                post("/graphql")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"query":"{ __typename }"}"""),
            ).andExpect(status().isOk)
            .andExpect(jsonPath("$.data.__typename").value("Query"))
    }

    @Test
    @DisplayName("Actuator health and Prometheus stay reachable for in-cluster probes and scraping")
    fun actuatorReachable() {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk)
        mockMvc.perform(get("/actuator/prometheus")).andExpect(status().isOk)
    }
}
