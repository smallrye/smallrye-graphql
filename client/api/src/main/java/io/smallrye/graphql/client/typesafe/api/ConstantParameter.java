package io.smallrye.graphql.client.typesafe.api;

import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * Sets an argument of the query to a constant value, so it doesn't have to be a parameter of the method,
 * e.g. when you request a team but always want only the active members:
 *
 * <pre>
 * &#64;GraphQlClientApi
 * interface TeamsApi {
 *     &#64;ConstantParameter(name = "members.active", value = "true")
 *     Team team(String teamName);
 * }
 * </pre>
 * <p>
 * Generates a request:
 *
 * <pre>
 * query team($teamName: String) {
 *   team(teamName: $teamName) {
 *     headQuarter
 *     members(active: true) {
 *       name
 *     }
 *   }
 * }
 * </pre>
 * <p>
 * Use {@link NestedParameter} if the caller should provide the value. Both can be used for different arguments of the
 * same field.
 */
@Retention(RUNTIME)
@Target(METHOD)
@Repeatable(ConstantParameters.class)
public @interface ConstantParameter {
    /**
     * The path of the fields delimited with a period, as in {@link NestedParameter}, followed by the name of the argument,
     * e.g. <code>teams.members.active</code>. Without a period, it's an argument of the operation itself.
     */
    String name();

    /**
     * The value as a GraphQL literal. It's written into the query as it is, e.g. <code>true</code>, <code>10</code>,
     * <code>[ACTIVE, RETIRED]</code> for a list of enum values, or <code>\"foo\"</code> for a string, including the quotes.
     */
    String value();
}
