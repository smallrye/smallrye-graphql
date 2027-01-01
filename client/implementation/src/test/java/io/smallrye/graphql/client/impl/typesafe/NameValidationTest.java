package io.smallrye.graphql.client.impl.typesafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Method;
import java.util.List;

import org.eclipse.microprofile.graphql.Name;
import org.junit.jupiter.api.Test;

import io.smallrye.graphql.client.impl.typesafe.reflection.MethodInvocation;
import io.smallrye.graphql.client.typesafe.api.Header;
import io.smallrye.graphql.client.typesafe.api.NestedParameter;

class NameValidationTest {

    interface FieldApi {
        Team team();
    }

    interface MethodApi {
        @Name("team(id: 1)")
        Team team();
    }

    interface ParameterApi {
        String team(@Name("team-id") int id);
    }

    interface NestedParameterApi {
        ValidTeam team(@NestedParameter("members") @Name("1st") int limit);
    }

    interface InputTypeApi {
        String team(List<Filter> filter);
    }

    @Name("my teams")
    interface NamespaceApi {
        String team();
    }

    interface EmptyNameApi {
        String team(@Name("") int id);
    }

    @Name("admin")
    interface ValidApi {
        @Name("_team2")
        ValidTeam team(@Name("ID_1") int id, @Header @Name("Custom-Header") String header);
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

    private static String build(Class<?> api) {
        Method method = api.getDeclaredMethods()[0];
        return new QueryBuilder(MethodInvocation.of(method, new Object[method.getParameterCount()])).build();
    }

    private static void assertFails(Class<?> api, String name, String element) {
        var exception = assertThrows(IllegalStateException.class, () -> build(api));

        assertEquals("SRGQLDC035017: The value '" + name + "' in the @Name annotation of " + element
                + " is not a valid GraphQL name", exception.getMessage());
    }

    @Test
    void shouldFailOnField() {
        assertFails(FieldApi.class, "members(active: true)",
                "field 'members' in " + Team.class.getName() + " in " + FieldApi.class.getName());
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
        assertFails(InputTypeApi.class, "Team Filter",
                Filter.class.getName() + " in java.util.List<" + Filter.class.getName() + ">");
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
    void shouldAcceptValidNamesAndHeaderNames() {
        assertEquals("query Admin_team2($id: Int!) { admin { _team2(ID_1: $id) {type:__typename members {name}} } }",
                build(ValidApi.class));
    }
}
