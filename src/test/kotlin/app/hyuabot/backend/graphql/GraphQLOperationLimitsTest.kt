package app.hyuabot.backend.graphql

import app.hyuabot.backend.config.GraphQLLimitsConfig
import graphql.analysis.QueryComplexityCalculator
import graphql.analysis.QueryTraverser
import graphql.analysis.QueryVisitorFieldEnvironment
import graphql.execution.CoercedVariables
import graphql.language.Document
import graphql.language.OperationDefinition
import graphql.parser.Parser
import graphql.schema.GraphQLEnumType
import graphql.schema.GraphQLInputObjectType
import graphql.schema.GraphQLNamedType
import graphql.schema.GraphQLSchema
import graphql.schema.GraphQLTypeUtil
import graphql.schema.idl.SchemaGenerator
import graphql.schema.idl.TypeUtil
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Every known client operation must stay within the GraphQL depth and complexity limits, so
 * the limits can be enforced without breaking any shipped app version.
 *
 * Depth and complexity are computed the same way as graphql-java's MaxQueryDepthInstrumentation
 * and MaxQueryComplexityInstrumentation (default calculator: 1 + child complexity per field).
 *
 * To also check operations from local client checkouts, run with
 * the environment variable `EXTRA_CLIENT_OPERATIONS_DIR=/path/to/dir` where each subdirectory holds one client's `.graphql` files.
 */
class GraphQLOperationLimitsTest {
    data class Measurement(
        val source: String,
        val operation: String,
        val depth: Int,
        val complexity: Int,
    )

    private fun readResource(path: String): String =
        checkNotNull(javaClass.getResourceAsStream(path)) { "Missing test resource $path" }
            .bufferedReader()
            .use { it.readText() }

    private val schema: GraphQLSchema = SchemaGenerator.createdMockedSchema(readResource("/schema/schema.graphqls"))

    private fun fixtureSources(): Map<String, String> =
        readResource("/client-operations/manifest.txt")
            .lineSequence()
            .map(String::trim)
            .filter(String::isNotEmpty)
            .groupBy { it.substringBefore('/') }
            .mapValues { (_, paths) -> paths.joinToString("\n") { readResource("/client-operations/$it") } }

    private fun extraSources(): Map<String, String> {
        val directory = System.getenv("EXTRA_CLIENT_OPERATIONS_DIR")?.let(::File) ?: return emptyMap()
        return directory
            .listFiles(File::isDirectory)
            .orEmpty()
            .associate { client ->
                "extra/${client.name}" to
                    client
                        .walk()
                        .filter { it.extension == "graphql" }
                        .sortedBy { it.name }
                        .joinToString("\n") { it.readText() }
            }
    }

    // Each client's operations are combined into one document so fragments defined in other files resolve.
    private fun measure(
        source: String,
        documentText: String,
    ): List<Measurement> {
        val document: Document = Parser().parseDocument(documentText)
        return document.getDefinitionsOfType(OperationDefinition::class.java).map { operation ->
            val variables = placeholderVariables(operation)
            val traverser =
                QueryTraverser
                    .newQueryTraverser()
                    .schema(schema)
                    .document(document)
                    .operationName(operation.name)
                    .coercedVariables(variables)
                    .build()
            val depth =
                traverser.reducePreOrder(
                    { environment, accumulated -> maxOf(pathLength(environment.parentEnvironment), accumulated) },
                    0,
                )
            val complexity =
                QueryComplexityCalculator
                    .newCalculator()
                    .fieldComplexityCalculator { _, childComplexity -> 1 + childComplexity }
                    .schema(schema)
                    .document(document)
                    .operationName(operation.name)
                    .variables(variables)
                    .build()
                    .calculate()
            Measurement(source, operation.name, depth, complexity)
        }
    }

    // Argument values do not affect depth or complexity, but required variables must be present.
    private fun placeholderVariables(operation: OperationDefinition): CoercedVariables =
        CoercedVariables.of(
            operation.variableDefinitions.associate {
                it.name to
                    placeholder(
                        TypeUtil.unwrapAll(it.type).name,
                        TypeUtil.isList(if (TypeUtil.isNonNull(it.type)) TypeUtil.unwrapOne(it.type) else it.type),
                    )
            },
        )

    private fun placeholder(
        typeName: String,
        isList: Boolean = false,
    ): Any {
        val value: Any =
            when (val type = schema.getType(typeName)) {
                is GraphQLInputObjectType ->
                    type.fieldDefinitions.associate { field ->
                        val fieldType = GraphQLTypeUtil.unwrapNonNull(field.type)
                        field.name to
                            placeholder(
                                GraphQLTypeUtil.unwrapAllAs<GraphQLNamedType>(fieldType).name,
                                GraphQLTypeUtil.isList(fieldType),
                            )
                    }
                is GraphQLEnumType -> type.values.first().value
                else ->
                    when (typeName) {
                        "Int" -> 1
                        "Float" -> 1.0
                        "Boolean" -> true
                        else -> "1"
                    }
            }
        return if (isList) listOf(value) else value
    }

    private fun pathLength(parent: QueryVisitorFieldEnvironment?): Int {
        var length = 1
        var current = parent
        while (current != null) {
            current = current.parentEnvironment
            length++
        }
        return length
    }

    @Test
    fun `every known client operation is within the GraphQL depth and complexity limits`() {
        val measurements = (fixtureSources() + extraSources()).flatMap { (source, text) -> measure(source, text) }
        assertTrue(measurements.size >= 54, "Expected every fixture operation to be measured")

        val deepest = measurements.maxBy { it.depth }
        val mostComplex = measurements.maxBy { it.complexity }
        println("GraphQL limits: ${measurements.size} operations, deepest=$deepest mostComplex=$mostComplex")
        measurements.groupBy { it.source }.forEach { (source, items) ->
            println(
                "GraphQL limits: $source ops=${items.size} maxDepth=${items.maxOf {
                    it.depth
                }} maxComplexity=${items.maxOf { it.complexity }}",
            )
        }

        measurements.forEach {
            assertTrue(it.depth <= GraphQLLimitsConfig.DEFAULT_MAX_DEPTH, "$it exceeds the depth limit")
            assertTrue(it.complexity <= GraphQLLimitsConfig.DEFAULT_MAX_COMPLEXITY, "$it exceeds the complexity limit")
        }
    }
}
