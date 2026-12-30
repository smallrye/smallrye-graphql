package io.smallrye.graphql.client.impl.typesafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Method;
import java.util.List;

import org.eclipse.microprofile.graphql.Name;
import org.junit.jupiter.api.Test;

import io.smallrye.graphql.client.impl.typesafe.reflection.MethodInvocation;
import io.smallrye.graphql.client.typesafe.api.ConstantParameter;
import io.smallrye.graphql.client.typesafe.api.NestedParameter;

class ConstantParameterQueryBuilderTest {

    interface UnknownPathApi {
        @ConstantParameter(name = "memberz.active", value = "true")
        Team team();
    }

    interface DuplicateParameterApi {
        @ConstantParameter(name = "members.active", value = "true")
        Team team(@NestedParameter("members") @Name("active") boolean active);
    }

    interface DuplicateConstantApi {
        @ConstantParameter(name = "members.active", value = "true")
        @ConstantParameter(name = "members.active", value = "false")
        Team team();
    }

    static class Hero {
        String name;
    }

    static class Team {
        List<Hero> members;
    }

    private static void assertFails(Class<?> api, String expectedMessage, Object... args) {
        Method method = api.getDeclaredMethods()[0];
        QueryBuilder queryBuilder = new QueryBuilder(MethodInvocation.of(method, args));

        var exception = assertThrows(IllegalStateException.class, queryBuilder::build);

        assertEquals(expectedMessage.replace("METHOD", api.getName() + "#team"), exception.getMessage());
    }

    @Test
    void shouldFailOnUnknownPath() {
        assertFails(UnknownPathApi.class,
                "SRGQLDC035015: The @ConstantParameter 'memberz.active' of METHOD doesn't belong to any field in the query");
    }

    @Test
    void shouldFailOnConstantAndParameterForTheSameArgument() {
        assertFails(DuplicateParameterApi.class,
                "SRGQLDC035016: The @ConstantParameter 'members.active' of METHOD sets an argument that is already set", true);
    }

    @Test
    void shouldFailOnTwoConstantsForTheSameArgument() {
        assertFails(DuplicateConstantApi.class,
                "SRGQLDC035016: The @ConstantParameter 'members.active' of METHOD sets an argument that is already set");
    }
}
