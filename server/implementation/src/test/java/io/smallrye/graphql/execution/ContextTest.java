package io.smallrye.graphql.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.json.Json;
import jakarta.json.JsonObject;

import org.junit.jupiter.api.Test;

import graphql.language.Document;
import graphql.schema.DataFetchingEnvironment;
import io.smallrye.graphql.execution.context.SmallRyeContext;
import io.smallrye.graphql.execution.context.SmallRyeContextManager;
import io.smallrye.graphql.execution.event.TestEventingService;

/**
 * Test the context
 *
 * @author Phillip Kruger (phillip.kruger@redhat.com)
 */
public class ContextTest extends ExecutionTestBase {

    @Test
    public void testContext() {
        JsonObject data = executeAndGetData(TEST_QUERY);

        JsonObject testObject = data.getJsonObject("testContext");

        assertNotNull(testObject);

        assertFalse(testObject.isNull("executionId"), "executionId should not be null");

        assertFalse(testObject.isNull("path"), "path should not be null");
        assertEquals("/testContext", testObject.getString("path"));

        assertFalse(testObject.isNull("query"), "query should not be null");
    }

    @Test
    public void testUnwrapDocument() {
        TestEventingService.reset();

        JsonObject data = executeAndGetData(TEST_QUERY);
        Document document = TestEventingService.beforeExecuteContext.unwrap(Document.class);
        assertNotNull(document, "unwrapped document was null");

        TestEventingService.reset();
    }

    @Test
    public void testUnwrapDataFetchingEnvironmentAfterExecute() {
        TestEventingService.reset();

        JsonObject data = executeAndGetData(TEST_QUERY);
        assertNotNull(data.getJsonObject("testContext"));
        assertNotNull(TestEventingService.afterExecuteContext, "afterExecute context was null");
        assertNotNull(TestEventingService.afterExecuteContext.unwrap(DataFetchingEnvironment.class),
                "unwrapped DataFetchingEnvironment was null in afterExecute");

        TestEventingService.reset();
    }

    @Test
    public void testFromInitialRequestDoesNotReusePreviousContext() {
        try {
            SmallRyeContext first = SmallRyeContextManager.fromInitialRequest(
                    Json.createObjectBuilder().add("query", "{ first }").build());
            first.setExecutionId("first");
            first.addExtension("key", "value");

            // Simulate a dangling ThreadLocal left behind on a pooled thread:
            // the next request must not inherit the previous one's state.
            SmallRyeContext second = SmallRyeContextManager.fromInitialRequest(
                    Json.createObjectBuilder().add("query", "{ second }").build());

            assertNotSame(first, second);
            assertSame(second, SmallRyeContextManager.getCurrentSmallRyeContext());
            assertNull(second.getExecutionId());
            assertTrue(second.getAddedExtensions().isEmpty());
        } finally {
            SmallRyeContextManager.clearCurrentSmallRyeContext();
        }
    }

    @Test
    public void testContextClearedAfterExecute() {
        executeAndGetData(TEST_QUERY);

        assertNull(SmallRyeContextManager.getCurrentSmallRyeContext(),
                "context should be cleared once the request is done");
    }

    private static final String TEST_QUERY = "{\n" +
            "  testContext {\n" +
            "    executionId\n" +
            "    path\n" +
            "    query\n" +
            "  }\n" +
            "}";

}
