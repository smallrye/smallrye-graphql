package io.smallrye.graphql.client.modelbuilder.helper;

import org.jboss.jandex.AnnotationInstance;

import io.smallrye.graphql.client.core.utils.validation.NameValidation;

/**
 * Checks the {@link org.eclipse.microprofile.graphql.Name} annotations that are written into the query. Don't use it for
 * headers: their names follow different rules.
 */
class NameValidator {
    private NameValidator() {
    }

    /**
     * @param annotation the annotation to check; may be <code>null</code>, if the element is not annotated
     * @param element the description of the annotated element, for the error message
     */
    static void validate(AnnotationInstance annotation, String element) {
        if (annotation == null) {
            return;
        }
        String name = annotation.value().asString();
        try {
            NameValidation.validateName(name);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("The value '" + name + "' in the @Name annotation of " + element
                    + " is not a valid GraphQL name", e);
        }
    }
}
