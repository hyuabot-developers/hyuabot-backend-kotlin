package app.hyuabot.backend.config

import graphql.analysis.MaxQueryComplexityInstrumentation
import graphql.analysis.MaxQueryDepthInstrumentation
import graphql.analysis.QueryComplexityInfo
import graphql.analysis.QueryDepthInfo
import graphql.execution.instrumentation.Instrumentation
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * Query depth and complexity limits for the public GraphQL endpoint.
 *
 * With `graphql.limits.enforce=false` (the default) an operation over a limit is only recorded:
 * a warning log and the `graphql.limit.exceeded` counter. With `true` it is aborted.
 * The defaults leave headroom above every known client operation (see GraphQLOperationLimitsTest).
 */
@Configuration
class GraphQLLimitsConfig(
    @param:Value("\${graphql.limits.max-depth:$DEFAULT_MAX_DEPTH}") private val maxDepth: Int,
    @param:Value("\${graphql.limits.max-complexity:$DEFAULT_MAX_COMPLEXITY}") private val maxComplexity: Int,
    @param:Value("\${graphql.limits.enforce:false}") private val enforce: Boolean,
    private val meterRegistry: MeterRegistry,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    @Bean
    fun maxQueryDepthInstrumentation(): Instrumentation = MaxQueryDepthInstrumentation(maxDepth, ::onDepthExceeded)

    @Bean
    fun maxQueryComplexityInstrumentation(): Instrumentation = MaxQueryComplexityInstrumentation(maxComplexity, ::onComplexityExceeded)

    private fun onDepthExceeded(info: QueryDepthInfo): Boolean = record("depth", info.depth, maxDepth)

    private fun onComplexityExceeded(info: QueryComplexityInfo): Boolean = record("complexity", info.complexity, maxComplexity)

    // Returns whether graphql-java should abort the operation.
    private fun record(
        kind: String,
        value: Int,
        limit: Int,
    ): Boolean {
        meterRegistry.counter(METRIC, "kind", kind, "enforced", enforce.toString()).increment()
        logger.warn("GraphQL operation {} {} exceeds limit {} (enforced={})", kind, value, limit, enforce)
        return enforce
    }

    companion object {
        const val METRIC = "graphql.limit.exceeded"
        const val DEFAULT_MAX_DEPTH = 12
        const val DEFAULT_MAX_COMPLEXITY = 300
    }
}
