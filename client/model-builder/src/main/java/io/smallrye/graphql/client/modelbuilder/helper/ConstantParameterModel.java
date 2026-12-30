package io.smallrye.graphql.client.modelbuilder.helper;

import org.jboss.jandex.AnnotationInstance;

/**
 * An argument with a constant value, i.e. a {@link io.smallrye.graphql.client.typesafe.api.ConstantParameter} annotation.
 */
public class ConstantParameterModel {
    private final String fullName;
    private final String value;

    ConstantParameterModel(AnnotationInstance annotation) {
        this.fullName = annotation.value("name").asString();
        this.value = annotation.value().asString();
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
