package io.smallrye.graphql.client.impl.typesafe.reflection;

import org.eclipse.microprofile.graphql.Name;

import io.smallrye.graphql.client.core.utils.validation.NameValidation;
import io.smallrye.graphql.client.impl.SmallRyeGraphQLClientMessages;

/**
 * Checks the {@link Name} annotations that are written into the query. Don't use it for headers: their names follow
 * different rules.
 */
public class NameValidator {
    private NameValidator() {
    }

    /**
     * @param annotation the annotation to check; may be <code>null</code>, if the element is not annotated
     * @param element the annotated element, for the error message
     */
    public static void validate(Name annotation, Object element) {
        if (annotation == null)
            return;
        try {
            NameValidation.validateName(annotation.value());
        } catch (IllegalArgumentException e) {
            throw SmallRyeGraphQLClientMessages.msg.invalidName(annotation.value(), element.toString(), e);
        }
    }
}
