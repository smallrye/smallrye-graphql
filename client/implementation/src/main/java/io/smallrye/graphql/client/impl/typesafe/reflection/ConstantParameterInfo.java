package io.smallrye.graphql.client.impl.typesafe.reflection;

import io.smallrye.graphql.client.typesafe.api.ConstantParameter;

/**
 * An argument with a constant value, i.e. a {@link ConstantParameter} annotation.
 */
public class ConstantParameterInfo {
    private final String fullName;
    private final String value;

    ConstantParameterInfo(ConstantParameter annotation) {
        this.fullName = annotation.name();
        this.value = annotation.value();
    }

    /**
     * The path of the field this argument belongs to; empty for an argument of the operation itself.
     */
    public String getPath() {
        int i = fullName.lastIndexOf('.');
        return (i < 0) ? "" : fullName.substring(0, i);
    }

    public String getName() {
        return fullName.substring(fullName.lastIndexOf('.') + 1);
    }

    public String getFullName() {
        return fullName;
    }

    public String getValue() {
        return value;
    }
}
