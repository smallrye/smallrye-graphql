package io.smallrye.graphql.client.model;

import static io.smallrye.graphql.api.DirectiveLocation.FIELD;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.util.List;

import org.jboss.jandex.Index;
import org.junit.jupiter.api.Test;

import io.smallrye.graphql.api.Directive;
import io.smallrye.graphql.client.modelbuilder.ClientModelBuilder;
import io.smallrye.graphql.client.typesafe.api.ConstantParameter;
import io.smallrye.graphql.client.typesafe.api.GraphQLClientApi;
import io.smallrye.graphql.client.typesafe.api.NestedParameter;

/**
 * In GraphQL, the directives of a field come after its arguments.
 */
class FieldDirectiveModelTest {

    @GraphQLClientApi
    interface NestedParameterApi {
        Team team(@NestedParameter({ "members", "sidekicks" }) int limit);
    }

    @GraphQLClientApi
    interface ConstantParameterApi {
        @ConstantParameter(name = "members.limit", value = "10")
        @ConstantParameter(name = "sidekicks.limit", value = "10")
        Team team();
    }

    static class Hero {
        String name;
    }

    static class Team {
        @PlainDirective
        List<Hero> members;

        @ValueDirective("some")
        List<Hero> sidekicks;
    }

    private static String buildQuery(Class<?> api, Class<?>... parameterTypes) throws IOException {
        var index = Index.of(api, Team.class, Hero.class, PlainDirective.class, ValueDirective.class, Directive.class);

        return ClientModelBuilder.build(index).getClientModelByConfigKey(api.getName())
                .getOperationMap().get(new MethodKey("team", parameterTypes));
    }

    @Test
    void shouldWriteDirectivesAfterNestedParameters() throws IOException {
        assertEquals("query team($limit: Int!) { team {" +
                "members(limit: $limit) @plainDirective {name} " +
                "sidekicks(limit: $limit) @valueDirective(value: \"some\") {name}} }",
                buildQuery(NestedParameterApi.class, int.class));
    }

    @Test
    void shouldWriteDirectivesAfterConstantParameters() throws IOException {
        assertEquals("query team { team {" +
                "members(limit: 10) @plainDirective {name} " +
                "sidekicks(limit: 10) @valueDirective(value: \"some\") {name}} }",
                buildQuery(ConstantParameterApi.class));
    }
}

@Directive(on = FIELD)
@interface PlainDirective {
}

@Directive(on = FIELD)
@interface ValueDirective {
    String value();
}
