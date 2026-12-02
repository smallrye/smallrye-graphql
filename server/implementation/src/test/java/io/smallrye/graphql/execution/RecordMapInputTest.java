package io.smallrye.graphql.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;

import jakarta.json.Json;
import jakarta.json.JsonObject;

import org.eclipse.microprofile.graphql.GraphQLApi;
import org.eclipse.microprofile.graphql.Name;
import org.eclipse.microprofile.graphql.Query;
import org.jboss.jandex.Index;
import org.jboss.jandex.IndexView;
import org.junit.jupiter.api.Test;

import io.smallrye.graphql.api.Entry;

class RecordMapInputTest extends ExecutionTestBase {

    @Override
    protected IndexView getIndex() {
        try {
            return Index.of(RecordMapApi.class, RecordWithMap.class, StrictRecordWithMap.class, PojoWithMap.class,
                    Entry.class);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void recordWithMapFieldCanBeUsedAsInput() {
        assertEcho("echoRecord", "Joe:a=1,b=2");
    }

    @Test
    void pojoWithMapFieldCanBeUsedAsInput() {
        assertEcho("echoPojo", "Joe:a=1,b=2");
    }

    @Test
    void recordWithCompactConstructorRejectingNullMapCanBeUsedAsInput() {
        assertEcho("echoStrictRecord", "Joe:a=1,b=2");
    }

    private void assertEcho(String operation, String expected) {
        String query = "{ result: " + operation + "(command: {" +
                "name: \"Joe\", " +
                "fields: [{key: \"a\", value: \"1\"}, {key: \"b\", value: \"2\"}]" +
                "}) }";
        JsonObject request = Json.createObjectBuilder().add("query", query).build();
        JsonObjectResponseWriter writer = new JsonObjectResponseWriter(request);
        executionService.executeSync(request, writer);
        JsonObject result = writer.getOutput();
        assertNull(result.get("errors"), result::toString);
        assertEquals(expected, result.getJsonObject("data").getString("result"));
    }

    @GraphQLApi
    public static class RecordMapApi {
        @Query
        public String echoRecord(@Name("command") RecordWithMap command) {
            return command.name() + ":" + joinFields(command.fields());
        }

        @Query
        public String echoPojo(@Name("command") PojoWithMap command) {
            return command.name + ":" + joinFields(command.fields);
        }

        @Query
        public String echoStrictRecord(@Name("command") StrictRecordWithMap command) {
            return command.name() + ":" + joinFields(command.fields());
        }

        private String joinFields(Map<String, String> fields) {
            return fields.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .map(e -> e.getKey() + "=" + e.getValue())
                    .reduce((a, b) -> a + "," + b)
                    .orElse("");
        }
    }

    public record RecordWithMap(String name, Map<String, String> fields) {
    }

    public record StrictRecordWithMap(String name, Map<String, String> fields) {
        public StrictRecordWithMap {
            fields = Map.copyOf(Objects.requireNonNull(fields, "fields must not be null"));
        }
    }

    public static class PojoWithMap {
        public String name;
        public Map<String, String> fields;
    }
}
