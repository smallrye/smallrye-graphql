package io.smallrye.graphql.client.impl.typesafe.json;

import static java.util.stream.Collectors.toList;
import static java.util.stream.Collectors.toSet;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collector;

import io.smallrye.graphql.client.InvalidResponseException;
import io.smallrye.graphql.client.impl.typesafe.CollectionUtils;
import io.smallrye.graphql.client.impl.typesafe.reflection.FieldInfo;
import io.smallrye.graphql.client.impl.typesafe.reflection.TypeInfo;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;

class JsonArrayReader extends Reader<ArrayNode> {

    private final boolean ignoreUnknownSubtypes;
    private Class<?> collectionType;
    private TypeInfo itemType;

    JsonArrayReader(TypeInfo type, Location location, ArrayNode value, FieldInfo field, boolean ignoreUnknownSubtypes) {
        super(type, location, value, field);
        this.ignoreUnknownSubtypes = ignoreUnknownSubtypes;
    }

    @Override
    Object read() {
        GraphQLClientValueHelper.check(location, value, type.isCollection());
        IndexedLocationBuilder locationBuilder = new IndexedLocationBuilder(location);
        List<Object> items = new ArrayList<>();
        for (JsonNode item : value) {
            // also count the ignored items, so the location is the index in the response
            Location itemLocation = locationBuilder.nextLocation();
            if (ignoreUnknownSubtypes && JsonObjectReader.isUnknownSubtype(getItemType(), item)) {
                JsonObjectReader.logIgnored(getItemType(), item);
                continue;
            }
            items.add(readItem(itemLocation, item));
        }
        return items.stream().collect(collector());
    }

    private Object readItem(Location itemLocation, JsonNode itemValue) {
        TypeInfo it = getItemType();
        if (itemValue.isNull() && it.isNonNull())
            throw new InvalidResponseException("invalid null " + itemLocation);
        return JsonReader.readJson(itemLocation, it, itemValue, field, ignoreUnknownSubtypes);
    }

    private Collector<Object, ?, ?> collector() {
        Class<?> ct = getCollectionType();
        if (ct.isArray()) {
            @SuppressWarnings("unchecked")
            Class<Object> rawItemType = (Class<Object>) getItemType().getRawType();
            return CollectionUtils.toArray(rawItemType);
        }
        if (Set.class.isAssignableFrom(ct))
            return toSet();
        assert List.class.isAssignableFrom(ct) || ct.equals(Collection.class)
                : "collection type " + ct.getName() + " not supported";
        return toList();
    }

    private Class<?> getCollectionType() {
        if (collectionType == null)
            collectionType = type.getRawType();
        return collectionType;
    }

    private TypeInfo getItemType() {
        if (itemType == null)
            itemType = type.getItemType();
        return itemType;
    }
}
