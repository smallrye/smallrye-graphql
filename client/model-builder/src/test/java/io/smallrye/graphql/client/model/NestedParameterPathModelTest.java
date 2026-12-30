package io.smallrye.graphql.client.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.util.List;

import org.eclipse.microprofile.graphql.Name;
import org.jboss.jandex.Index;
import org.junit.jupiter.api.Test;

import io.smallrye.graphql.client.modelbuilder.ClientModelBuilder;
import io.smallrye.graphql.client.typesafe.api.GraphQLClientApi;
import io.smallrye.graphql.client.typesafe.api.NestedParameter;

class NestedParameterPathModelTest {

    @GraphQLClientApi
    interface TypoApi {
        Team team(@NestedParameter("memberz") int limit);
    }

    @GraphQLClientApi
    interface DeepTypoApi {
        Team team(@NestedParameter("members.friendz") int limit);
    }

    @GraphQLClientApi
    interface TypoInListApi {
        Team team(@NestedParameter({ "members", "sidekickz" }) int limit);
    }

    @GraphQLClientApi
    interface RenamedApi {
        Team team(@NestedParameter("supporters") int limit);
    }

    @GraphQLClientApi
    interface ValidApi {
        Team team(@NestedParameter({ "members", "members.friends", "fans" }) int limit);
    }

    interface ParentWithTypoApi {
        Team team(@NestedParameter("memberz") int limit);
    }

    @GraphQLClientApi
    interface OverridingApi extends ParentWithTypoApi {
        @Override
        Team team(@NestedParameter("members") int limit);
    }

    @GraphQLClientApi
    interface InheritingApi extends ParentWithTypoApi {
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

    private static ClientModels build(Class<?> api) throws IOException {
        return ClientModelBuilder.build(Index.of(api, Team.class, Hero.class, Friend.class));
    }

    private static void assertFails(Class<?> api, String path) {
        var exception = assertThrows(IllegalStateException.class, () -> build(api));

        assertEquals("The path '" + path + "' in the @NestedParameter annotation of parameter 'limit' in "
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
    void shouldAcceptKnownPaths() throws IOException {
        var query = build(ValidApi.class).getClientModelByConfigKey(ValidApi.class.getName())
                .getOperationMap().get(new MethodKey("team", new Class[] { int.class }));

        assertEquals("query team($limit: Int!) { team {" +
                "members(limit: $limit) {name friends(limit: $limit) {name}} " +
                "sidekicks {name} " +
                "fans:supporters(limit: $limit) {name}} }", query);
    }

    @Test
    void shouldIgnoreUnknownPathInOverriddenMethod() throws IOException {
        var index = Index.of(OverridingApi.class, ParentWithTypoApi.class, Team.class, Hero.class, Friend.class);

        var query = ClientModelBuilder.build(index).getClientModelByConfigKey(OverridingApi.class.getName())
                .getOperationMap().get(new MethodKey("team", new Class[] { int.class }));

        assertEquals("query team($limit: Int!) { team {" +
                "members(limit: $limit) {name friends {name}} " +
                "sidekicks {name} " +
                "fans:supporters {name}} }", query);
    }

    @Test
    void shouldFailOnUnknownPathInInheritedMethod() throws IOException {
        var index = Index.of(InheritingApi.class, ParentWithTypoApi.class, Team.class, Hero.class, Friend.class);

        var exception = assertThrows(IllegalStateException.class, () -> ClientModelBuilder.build(index));

        assertEquals("The path 'memberz' in the @NestedParameter annotation of parameter 'limit' in "
                + ParentWithTypoApi.class.getName() + "#team doesn't match any field in the query", exception.getMessage());
    }
}
