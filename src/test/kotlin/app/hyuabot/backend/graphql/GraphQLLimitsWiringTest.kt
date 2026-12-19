package app.hyuabot.backend.graphql

import app.hyuabot.backend.config.GraphQLLimitsConfig
import io.micrometer.core.instrument.MeterRegistry
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

/** Checks that the depth and complexity instrumentations are wired into the real GraphQL endpoint. */
class GraphQLLimitsWiringTest {
    private fun MockMvc.query(text: String) =
        perform(
            post("/graphql")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"query":"$text"}"""),
        )

    @Nested
    @SpringBootTest(properties = ["graphql.limits.max-depth=1", "graphql.limits.max-complexity=1"])
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    inner class ObserveMode {
        @Autowired
        private lateinit var mockMvc: MockMvc

        @Autowired
        private lateinit var meterRegistry: MeterRegistry

        private fun exceeded(kind: String) =
            meterRegistry
                .find(GraphQLLimitsConfig.METRIC)
                .tags("kind", kind, "enforced", "false")
                .counter()
                ?.count() ?: 0.0

        @Test
        @DisplayName("Over-limit operations still run and are counted")
        fun recordsWithoutAborting() {
            val depthBefore = exceeded("depth")
            val complexityBefore = exceeded("complexity")

            mockMvc
                .query("{ calendar { version } }")
                .andExpect(status().isOk)

            assertTrue(exceeded("depth") > depthBefore)
            assertTrue(exceeded("complexity") > complexityBefore)
        }
    }

    @Nested
    @SpringBootTest(properties = ["graphql.limits.max-depth=1", "graphql.limits.enforce=true"])
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    inner class EnforceMode {
        @Autowired
        private lateinit var mockMvc: MockMvc

        @Test
        @DisplayName("Over-limit operations are aborted")
        fun aborts() {
            mockMvc
                .query("{ calendar { version } }")
                .andExpect(jsonPath("$.errors[0].message").value("maximum query depth exceeded 2 > 1"))
        }

        @Test
        @DisplayName("Operations within the limits run normally")
        fun allowsWithinLimits() {
            mockMvc
                .query("{ __typename }")
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.data.__typename").value("Query"))
        }
    }
}
