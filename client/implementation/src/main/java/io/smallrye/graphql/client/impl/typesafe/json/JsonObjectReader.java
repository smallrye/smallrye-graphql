package io.smallrye.graphql.client.impl.typesafe.json;

import static io.smallrye.graphql.client.impl.typesafe.json.GraphQLClientValueHelper.check;
import static io.smallrye.graphql.client.impl.typesafe.json.JsonReader.readJson;
import static io.smallrye.graphql.client.impl.typesafe.json.JsonUtils.toMap;

import java.util.Map;

import org.jboss.logging.Logger;

import io.smallrye.graphql.client.InvalidResponseException;
import io.smallrye.graphql.client.impl.SmallRyeGraphQLClientMessages;
import io.smallrye.graphql.client.impl.typesafe.reflection.FieldInfo;
import io.smallrye.graphql.client.impl.typesafe.reflection.TypeInfo;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

class JsonObjectReader extends Reader<ObjectNode> {
    private static final Logger log = Logger.getLogger(JsonObjectReader.class);

    private final boolean ignoreUnknownSubtypes;

    JsonObjectReader(TypeInfo type, Location location, ObjectNode value, FieldInfo field, boolean ignoreUnknownSubtypes) {
        super(type, location, value, field);
        this.ignoreUnknownSubtypes = ignoreUnknownSubtypes;
    }

    /**
     * Is this value an object of a union or interface type, but with a <code>__typename</code> that is not declared there?
     * A missing <code>__typename</code> is not an unknown subtype, but an invalid response.
     */
    static boolean isUnknownSubtype(TypeInfo type, JsonNode value) {
        type = unwrap(type);
        if (!value.isObject() || !(type.isUnion() || type.isInterface()) || type.isCollection() || type.isMap())
            return false;
        JsonNode typename = value.get("__typename");
        return typename != null && !typename.isNull() && type.subtype(typename.asText()).isEmpty();
    }

    static void logIgnored(TypeInfo type, JsonNode value) {
        log.debugf("ignoring %s: it is not a known subtype of %s", value.get("__typename").asText(),
                unwrap(type).getTypeName());
    }

    private static TypeInfo unwrap(TypeInfo type) {
        while (type.isOptional() || type.isErrorOr() || type.isAsync())
            type = type.getItemType();
        return type;
    }

    @Override
    Object read() {
        check(location, value, !type.isCollection() && !type.isScalar());
        if (Map.class.equals(type.getRawType()))
            return toMap(value);
        return readObject();
    }

    private Object readObject() {
        if (type.isUnion() || type.isInterface()) {
            JsonNode typenameNode = value.get("__typename");
            if (typenameNode == null || typenameNode.isNull())
                throw new InvalidResponseException("missing __typename for " + location);
            if (ignoreUnknownSubtypes && isUnknownSubtype(type, value)) {
                logIgnored(type, value);
                return null;
            }
            String typename = typenameNode.asText();
            var subtype = type.subtype(typename)
                    .orElseThrow(() -> SmallRyeGraphQLClientMessages.msg.unknownSubtype(typename, type.getTypeName()));
            var instance = subtype.newInstance(new Object[0]);
            subtype.fields().forEach(field -> {
                Object fieldValue = buildValue(location, value, field);
                field.set(instance, fieldValue);
            });
            return instance;
        } else if (type.isRecord()) {
            Object[] values = type.fields().map(field -> buildValue(location, value, field)).toArray(Object[]::new);
            return newInstance(values);
        } else {
            Object instance = newInstance();
            type.fields().forEach(field -> {
                Object fieldValue = buildValue(location, value, field);
                field.set(instance, fieldValue);
            });
            return instance;
        }
    }

    private Object newInstance(Object[] parameters) {
        try {
            return type.newInstance(parameters);
        } catch (Exception e) {
            throw SmallRyeGraphQLClientMessages.msg.cannotInstantiateDomainObject(location.toString(), e);
        }
    }

    private Object newInstance() {
        return newInstance(new Object[0]);
    }

    private Object buildValue(Location location, ObjectNode value, FieldInfo field) {
        String fieldName = field.getAlias().orElseGet(field::getName);
        Location fieldLocation = new Location(field.getType(), location.getDescription() + "." + fieldName);
        JsonNode jsonFieldValue = value.get(fieldName);
        if (jsonFieldValue == null) {
            if (field.isNonNull())
                throw new InvalidResponseException("missing " + fieldLocation);
            return null;
        }
        return readJson(fieldLocation, field.getType(), jsonFieldValue, field, ignoreUnknownSubtypes);
    }
}
