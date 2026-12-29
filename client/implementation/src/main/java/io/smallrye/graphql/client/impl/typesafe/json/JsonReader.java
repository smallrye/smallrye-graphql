package io.smallrye.graphql.client.impl.typesafe.json;

import static io.smallrye.graphql.client.impl.typesafe.json.JsonUtils.isListOf;
import static java.util.stream.Collectors.toList;

import java.io.StringReader;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.stream.StreamSupport;

import jakarta.json.Json;
import jakarta.json.JsonValue;
import jakarta.json.stream.JsonParser;

import org.jboss.logging.Logger;

import io.smallrye.graphql.client.GraphQLClientException;
import io.smallrye.graphql.client.GraphQLError;
import io.smallrye.graphql.client.InvalidResponseException;
import io.smallrye.graphql.client.impl.ResponseReader;
import io.smallrye.graphql.client.impl.typesafe.reflection.FieldInfo;
import io.smallrye.graphql.client.impl.typesafe.reflection.TypeInfo;
import io.smallrye.graphql.client.typesafe.api.ErrorOr;
import io.smallrye.graphql.client.typesafe.api.TypesafeResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

public class JsonReader extends Reader<JsonNode> {
    public static Object readJson(String description, TypeInfo type, JsonNode value, FieldInfo field) {
        return readJson(description, type, value, field, false);
    }

    public static Object readJson(String description, TypeInfo type, JsonNode value, FieldInfo field,
            boolean ignoreUnknownSubtypes) {
        return readJson(new Location(type, description), type, value, field, ignoreUnknownSubtypes);
    }

    public static Object readJsonTypesafeResponse(String description, TypeInfo type, JsonNode value, FieldInfo field,
            boolean ignoreUnknownSubtypes) {
        return new JsonReader(type, new Location(type, description), value, field, ignoreUnknownSubtypes)
                .typesafeResponseRead();
    }

    /**
     * Is this value an object with a <code>__typename</code> that is not declared as a subtype of this union or interface?
     */
    public static boolean isUnknownSubtype(TypeInfo type, JsonNode value) {
        return JsonObjectReader.isUnknownSubtype(type, value);
    }

    static Object readJson(Location location, TypeInfo type, JsonNode value, FieldInfo field,
            boolean ignoreUnknownSubtypes) {
        return new JsonReader(type, location, value, field, ignoreUnknownSubtypes).read();
    }

    private final boolean ignoreUnknownSubtypes;

    private JsonReader(TypeInfo type, Location location, JsonNode value, FieldInfo field, boolean ignoreUnknownSubtypes) {
        super(type, location, value, field);
        this.ignoreUnknownSubtypes = ignoreUnknownSubtypes;
    }

    private static final Logger log = Logger.getLogger(JsonReader.class);

    @Override
    Object read() {
        if (type.isOptional())
            return Optional.ofNullable(readJson(location, type.getItemType(), value, field, ignoreUnknownSubtypes));
        if (type.isAsync()) {
            return readJson(location, type.getItemType(), value, field, ignoreUnknownSubtypes);
        }
        if (type.isErrorOr())
            return readErrorOr();
        if (type.isTypesafeResponse())
            throw new IllegalArgumentException("TypesafeResponse type should be only on the highest level of recursion");
        if (isListOfErrors(value) && !isGraphQlErrorsType())
            throw cantApplyErrors(readGraphQlClientErrors());

        if (type.isJson()) {
            if (type.isJakartaJson()) {
                return extractFieldValue(value);
            }
            return value;
        }

        Reader<?> reader = reader(location);
        Object result = reader.read();
        if (type.isOptionalNumber() && result == null)
            return optionalNumberEmpty();
        return result;
    }

    private JsonValue extractFieldValue(JsonNode value) {
        if (!JsonUtils.IS_PARSON_PRESENT) {
            throw new UnsupportedOperationException(
                    "Unable to create JsonParser: is Parsson present and loaded in the classpath?");
        }
        try (JsonParser parser = Json.createParser(new StringReader(value.toString()))) {
            JsonValue result = null;
            int i = 0;
            while (parser.hasNext()) {
                // it should be one
                if (i != 0) {
                    throw new IllegalArgumentException(
                            String.format("too many elements in field \"%s\": expected 1", field.getName()));
                }
                JsonParser.Event event = parser.next();
                result = parser.getValue();
                ++i;
            }
            parser.close();
            return result;
        }
    }

    Object typesafeResponseRead() {
        if (!type.isTypesafeResponse()) {
            throw new IllegalArgumentException("Type should be TypesafeResponse");
        }
        return readTypesafeResponse();
    }

    private TypesafeResponse<Object> readTypesafeResponse() {
        if (isListOfErrors(value))
            return TypesafeResponse.ofErrors(readGraphQlClientErrors());
        return TypesafeResponse.of(readJson(location, type.getItemType(), value, field, ignoreUnknownSubtypes));
    }

    private ErrorOr<Object> readErrorOr() {
        if (isListOfErrors(value))
            return ErrorOr.ofErrors(readGraphQlClientErrors());
        return ErrorOr.of(readJson(location, type.getItemType(), value, field, ignoreUnknownSubtypes));
    }

    private List<GraphQLError> readGraphQlClientErrors() {
        return StreamSupport.stream(value.spliterator(), false)
                .map(ResponseReader::readError)
                .collect(toList());
    }

    private boolean isListOfErrors(JsonNode jsonValue) {
        return isListOf(jsonValue, ErrorOr.class.getSimpleName());
    }

    private boolean isGraphQlErrorsType() {
        return GraphQLError.class.isAssignableFrom(type.getRawType());
    }

    private GraphQLClientException cantApplyErrors(List<GraphQLError> errors) {
        return new GraphQLClientException("errors from service (and we can't apply them to a " + location + "; see ErrorOr)",
                errors);
    }

    private Reader<?> reader(Location location) {
        switch (value.getNodeType()) {
            case ARRAY: {
                if (!type.isMap() && type.isCollection()) {
                    return new JsonArrayReader(type, location, (ArrayNode) value, field, ignoreUnknownSubtypes);
                } else if (type.isMap()) {
                    return new JsonMapReader(type, location, (ArrayNode) value, field, ignoreUnknownSubtypes);
                } else {
                    throw new InvalidResponseException(
                            "invalid " + type.getTypeName() + " value for " + location.getDescription() + ": " + value);
                }
            }
            case OBJECT:
                return new JsonObjectReader(type, location, (ObjectNode) value, field, ignoreUnknownSubtypes);
            case STRING:
                return new JsonStringReader(type, location, value, field);
            case NUMBER:
                return new JsonNumberReader(type, location, value, field);
            case BOOLEAN:
                return new JsonBooleanReader(type, location, value, field);
            case NULL:
            case MISSING:
                return new JsonNullReader(type, location, value, field);
            default:
                break;
        }
        throw new InvalidResponseException("unexpected value type for " + location.getDescription() + ": " + value);
    }

    private Object optionalNumberEmpty() {
        Object result = null;
        if (type.getTypeName().equals("java.util.OptionalInt")) {
            result = OptionalInt.empty();
        } else if (type.getTypeName().equals("java.util.OptionalLong")) {
            result = OptionalLong.empty();
        } else if (type.getTypeName().equals("java.util.OptionalDouble")) {
            result = OptionalDouble.empty();
        }
        return result;

    }
}
