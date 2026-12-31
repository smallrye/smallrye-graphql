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
import io.smallrye.graphql.client.typesafe.api.Header;
import io.smallrye.graphql.client.typesafe.api.NestedParameter;

class NameValidationModelTest {

    @GraphQLClientApi
    interface FieldApi {
        Team team();
    }

    @GraphQLClientApi
    interface MethodApi {
        @Name("team(id: 1)")
        Team team();
    }

    @GraphQLClientApi
    interface ParameterApi {
        String team(@Name("team-id") int id);
    }

    @GraphQLClientApi
    interface NestedParameterApi {
        ValidTeam team(@NestedParameter("members") @Name("1st") int limit);
    }

    @GraphQLClientApi
    interface InputTypeApi {
        String team(List<Filter> filter);
    }

    @Name("my teams")
    @GraphQLClientApi
    interface NamespaceApi {
        String team();
    }

    @GraphQLClientApi
    interface EmptyNameApi {
        String team(@Name("") int id);
    }

    @Name("admin")
    @GraphQLClientApi
    interface ValidApi {
        @Name("_team2")
        ValidTeam team(@Name("ID_1") int id, @Header @Name("Custom-Header") String header);
    }

    @GraphQLClientApi
    @Header(name = "", method = "token")
    interface HeaderMethodApi {
        @Name("Custom-Header")
        static String token() {
            return "token";
        }

        String team();
    }

    static class Hero {
        String name;
    }

    static class Team {
        @Name("members(active: true)")
        List<Hero> members;
    }

    static class ValidTeam {
        @Name("__typename")
        String type;
        List<Hero> members;
    }

    @Name("Team Filter")
    static class Filter {
        String name;
    }

    private static String build(Class<?> api, Class<?>... parameterTypes) throws IOException {
        return ClientModelBuilder.build(Index.of(api, Team.class, ValidTeam.class, Hero.class, Filter.class))
                .getClientModelByConfigKey(api.getName())
                .getOperationMap().get(new MethodKey("team", parameterTypes));
    }

    private static void assertFails(Class<?> api, String name, String element) {
        var exception = assertThrows(IllegalStateException.class, () -> build(api));

        assertEquals("The value '" + name + "' in the @Name annotation of " + element
                + " is not a valid GraphQL name", exception.getMessage());
    }

    @Test
    void shouldFailOnField() {
        assertFails(FieldApi.class, "members(active: true)", "field 'members' in " + Team.class.getName());
    }

    @Test
    void shouldFailOnMethod() {
        assertFails(MethodApi.class, "team(id: 1)", MethodApi.class.getName() + "#team");
    }

    @Test
    void shouldFailOnParameter() {
        assertFails(ParameterApi.class, "team-id", "parameter 'id' in " + ParameterApi.class.getName() + "#team");
    }

    @Test
    void shouldFailOnNestedParameter() {
        assertFails(NestedParameterApi.class, "1st",
                "parameter 'limit' in " + NestedParameterApi.class.getName() + "#team");
    }

    @Test
    void shouldFailOnInputType() {
        assertFails(InputTypeApi.class, "Team Filter", Filter.class.getName());
    }

    @Test
    void shouldFailOnNamespace() {
        assertFails(NamespaceApi.class, "my teams", NamespaceApi.class.getName());
    }

    @Test
    void shouldFailOnEmptyName() {
        assertFails(EmptyNameApi.class, "", "parameter 'id' in " + EmptyNameApi.class.getName() + "#team");
    }

    @Test
    void shouldAcceptValidNamesAndHeaderNames() throws IOException {
        assertEquals("query Admin_team2($id: Int!) { admin { _team2(ID_1: $id) {type:__typename members {name}} } }",
                build(ValidApi.class, int.class, String.class));
    }

    @Test
    void shouldAcceptHeaderNameOnStaticMethod() throws IOException {
        assertEquals("query team { team }", build(HeaderMethodApi.class));
    }
}
