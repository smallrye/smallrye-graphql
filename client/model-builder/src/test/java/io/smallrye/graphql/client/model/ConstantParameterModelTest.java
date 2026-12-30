package io.smallrye.graphql.client.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.util.List;

import org.eclipse.microprofile.graphql.Name;
import org.jboss.jandex.Index;
import org.junit.jupiter.api.Test;

import io.smallrye.graphql.client.modelbuilder.ClientModelBuilder;
import io.smallrye.graphql.client.typesafe.api.ConstantParameter;
import io.smallrye.graphql.client.typesafe.api.GraphQLClientApi;
import io.smallrye.graphql.client.typesafe.api.NestedParameter;

/**
 * The valid cases are tested in the TCK, for both query builders.
 */
class ConstantParameterModelTest {

    @GraphQLClientApi
    interface UnknownPathApi {
        @ConstantParameter(name = "memberz.active", value = "true")
        Team team();
    }

    @GraphQLClientApi
    interface DuplicateParameterApi {
        @ConstantParameter(name = "members.active", value = "true")
        Team team(@NestedParameter("members") @Name("active") boolean active);
    }

    @GraphQLClientApi
    interface DuplicateConstantApi {
        @ConstantParameter(name = "members.active", value = "true")
        @ConstantParameter(name = "members.active", value = "false")
        Team team();
    }

    interface ParentWithTypoApi {
        @ConstantParameter(name = "memberz.active", value = "true")
        Team team();
    }

    @GraphQLClientApi
    interface OverridingApi extends ParentWithTypoApi {
        @Override
        @ConstantParameter(name = "members.active", value = "true")
        Team team();
    }

    static class Hero {
        String name;
    }

    static class Team {
        List<Hero> members;
    }

    private static void assertFails(Class<?> api, String expectedMessage) throws IOException {
        Index index = Index.of(api, Team.class, Hero.class);

        var exception = assertThrows(IllegalStateException.class, () -> ClientModelBuilder.build(index));

        assertEquals(expectedMessage.replace("METHOD", api.getName() + "#team"), exception.getMessage());
    }

    @Test
    void shouldFailOnUnknownPath() throws IOException {
        assertFails(UnknownPathApi.class,
                "The @ConstantParameter 'memberz.active' of METHOD doesn't belong to any field in the query");
    }

    @Test
    void shouldFailOnConstantAndParameterForTheSameArgument() throws IOException {
        assertFails(DuplicateParameterApi.class,
                "The @ConstantParameter 'members.active' of METHOD sets an argument that is already set");
    }

    @Test
    void shouldFailOnTwoConstantsForTheSameArgument() throws IOException {
        assertFails(DuplicateConstantApi.class,
                "The @ConstantParameter 'members.active' of METHOD sets an argument that is already set");
    }

    @Test
    void shouldIgnoreUnknownPathInOverriddenMethod() throws IOException {
        Index index = Index.of(OverridingApi.class, ParentWithTypoApi.class, Team.class, Hero.class);

        var query = ClientModelBuilder.build(index).getClientModelByConfigKey(OverridingApi.class.getName())
                .getOperationMap().get(new MethodKey("team", new Class[0]));

        assertEquals("query team { team {members(active: true) {name}} }", query);
    }
}
