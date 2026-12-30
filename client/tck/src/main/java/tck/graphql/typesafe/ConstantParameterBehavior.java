package tck.graphql.typesafe;

import static org.assertj.core.api.BDDAssertions.then;

import java.util.List;

import org.eclipse.microprofile.graphql.Name;
import org.junit.jupiter.api.Test;

import io.smallrye.graphql.client.typesafe.api.ConstantParameter;
import io.smallrye.graphql.client.typesafe.api.GraphQLClientApi;
import io.smallrye.graphql.client.typesafe.api.Multiple;
import io.smallrye.graphql.client.typesafe.api.NestedParameter;

class ConstantParameterBehavior {
    private final TypesafeGraphQLClientFixture fixture = TypesafeGraphQLClientFixture.load();

    static class SuperHero {
        String name;
    }

    static class Team {
        List<SuperHero> members;
    }

    static class Universe {
        List<Team> teams;
    }

    @Multiple
    static class TeamPair {
        @Name("team")
        Team left;
        @Name("team")
        Team right;
    }

    @GraphQLClientApi
    interface ConstantApi {
        @ConstantParameter(name = "members.active", value = "true")
        Team nested(String teamName);

        @ConstantParameter(name = "teams.members.roles", value = "[LEADER, SIDEKICK]")
        Universe deeplyNested();

        @ConstantParameter(name = "members.active", value = "true")
        @ConstantParameter(name = "members.first", value = "10")
        @ConstantParameter(name = "members.origin", value = "\"Earth\"")
        Team repeated();

        @ConstantParameter(name = "active", value = "true")
        Team root();

        @ConstantParameter(name = "active", value = "true")
        Team rootAndParameter(String teamName);

        @ConstantParameter(name = "members.active", value = "true")
        Team nestedAndParameter(@NestedParameter("members") int first);

        @ConstantParameter(name = "left.name", value = "\"endgame\"")
        @ConstantParameter(name = "right.name", value = "\"x-men\"")
        TeamPair multiple();
    }

    private ConstantApi api(String data) {
        fixture.returnsData(data);
        return fixture.build(ConstantApi.class);
    }

    @Test
    void shouldAddConstantToNestedField() {
        Team team = api("'nested':{'members':[{'name':'Groot'}]}").nested("endgame");

        then(fixture.query()).isEqualTo("query nested($teamName: String) { nested(teamName: $teamName) " +
                "{members(active: true) {name}} }");
        then(fixture.variables()).isEqualTo("{'teamName':'endgame'}");
        then(team.members.get(0).name).isEqualTo("Groot");
    }

    @Test
    void shouldAddListOfEnumsToDeeplyNestedField() {
        api("'deeplyNested':{'teams':[]}").deeplyNested();

        then(fixture.query()).isEqualTo("query deeplyNested { deeplyNested " +
                "{teams {members(roles: [LEADER, SIDEKICK]) {name}}} }");
    }

    @Test
    void shouldAddRepeatedConstants() {
        api("'repeated':{'members':[]}").repeated();

        then(fixture.query()).isEqualTo("query repeated { repeated " +
                "{members(active: true, first: 10, origin: 'Earth') {name}} }");
    }

    @Test
    void shouldAddConstantToOperation() {
        api("'root':{'members':[]}").root();

        then(fixture.query()).isEqualTo("query root { root(active: true) {members {name}} }");
    }

    @Test
    void shouldAddConstantToOperationWithParameter() {
        api("'rootAndParameter':{'members':[]}").rootAndParameter("endgame");

        then(fixture.query()).isEqualTo("query rootAndParameter($teamName: String) { " +
                "rootAndParameter(teamName: $teamName, active: true) {members {name}} }");
    }

    @Test
    void shouldAddConstantToNestedFieldWithParameter() {
        api("'nestedAndParameter':{'members':[]}").nestedAndParameter(3);

        then(fixture.query()).isEqualTo("query nestedAndParameter($first: Int!) { nestedAndParameter " +
                "{members(first: $first, active: true) {name}} }");
        then(fixture.variables()).isEqualTo("{'first':3}");
    }

    @Test
    void shouldAddConstantsToMultiple() {
        api("'left':{'members':[]},'right':{'members':[]}").multiple();

        then(fixture.query()).isEqualTo("query multiple {left:team(name: 'endgame') {members {name}} " +
                "right:team(name: 'x-men') {members {name}}}");
    }
}
