package io.smallrye.graphql.client.impl.typesafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.eclipse.microprofile.graphql.Name;
import org.junit.jupiter.api.Test;

import io.smallrye.graphql.client.impl.typesafe.reflection.MethodInvocation;
import io.smallrye.graphql.client.typesafe.api.NestedParameter;

class NestedParameterPathTest {

    interface TypoApi {
        Team team(@NestedParameter("memberz") int limit);
    }

    interface DeepTypoApi {
        Team team(@NestedParameter("members.friendz") int limit);
    }

    interface TypoInListApi {
        Team team(@NestedParameter({ "members", "sidekickz" }) int limit);
    }

    interface RenamedApi {
        Team team(@NestedParameter("supporters") int limit);
    }

    interface ValidApi {
        Team team(@NestedParameter({ "members", "members.friends", "fans" }) int limit);
    }

    static class Hero {
        String name;
        List<Friend> friends;
    }

    static class Friend {
        String name;
    }

    static class Team {
        List<Hero> members;
        List<Friend> sidekicks;
        @Name("supporters")
        List<Friend> fans;
    }

    private static QueryBuilder queryBuilder(Class<?> api) {
        return new QueryBuilder(MethodInvocation.of(api.getDeclaredMethods()[0], 3));
    }

    private static void assertFails(Class<?> api, String path) {
        QueryBuilder queryBuilder = queryBuilder(api);

        var exception = assertThrows(IllegalStateException.class, queryBuilder::build);

        assertEquals("SRGQLDC035014: The path '" + path + "' in the @NestedParameter annotation of parameter 'limit' in "
                + api.getName() + "#team doesn't match any field in the query", exception.getMessage());
    }

    @Test
    void shouldFailOnUnknownPath() {
        assertFails(TypoApi.class, "memberz");
    }

    @Test
    void shouldFailOnUnknownDeepPath() {
        assertFails(DeepTypoApi.class, "members.friendz");
    }

    @Test
    void shouldFailOnOneUnknownPathInList() {
        assertFails(TypoInListApi.class, "sidekickz");
    }

    @Test
    void shouldFailOnGraphQlNameOfRenamedField() {
        assertFails(RenamedApi.class, "supporters");
    }

    @Test
    void shouldAcceptKnownPaths() {
        assertEquals("query team($limit: Int!) { team {" +
                "members(limit: $limit) {name friends(limit: $limit) {name}} " +
                "sidekicks {name} " +
                "fans:supporters(limit: $limit) {name}} }", queryBuilder(ValidApi.class).build());
    }
}
