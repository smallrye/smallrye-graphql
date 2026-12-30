package io.smallrye.graphql.client.typesafe.api;

import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * The container of multiple {@link ConstantParameter} annotations.
 */
@Retention(RUNTIME)
@Target(METHOD)
public @interface ConstantParameters {
    ConstantParameter[] value();
}
