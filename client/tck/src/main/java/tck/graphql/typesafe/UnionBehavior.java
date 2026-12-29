package tck.graphql.typesafe;

import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.BDDAssertions.then;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import jakarta.json.bind.annotation.JsonbSubtype;
import jakarta.json.bind.annotation.JsonbTypeInfo;

import org.eclipse.microprofile.graphql.NonNull;
import org.eclipse.microprofile.graphql.Type;
import org.junit.jupiter.api.Test;

import io.smallrye.graphql.api.Union;
import io.smallrye.graphql.client.InvalidResponseException;
import io.smallrye.graphql.client.typesafe.api.ErrorOr;
import io.smallrye.graphql.client.typesafe.api.GraphQLClientApi;
import io.smallrye.graphql.client.typesafe.api.TypesafeResponse;
import io.smallrye.mutiny.Uni;

class UnionBehavior {
    private final TypesafeGraphQLClientFixture fixture = TypesafeGraphQLClientFixture.load();

    @Union
    @JsonbTypeInfo(key = "__typename", value = {
            @JsonbSubtype(alias = "SuperHero", type = SuperHero.class),
            @JsonbSubtype(alias = "NotFound", type = NotFound.class)
    })
    public interface SuperHeroResponse {
    }

    public static class SuperHero implements SuperHeroResponse {
        String name;

        String getName() {
            return name;
        }
    }

    @Type("SuperHeroNotFound")
    public static class NotFound implements SuperHeroResponse {
        String message;

        String getMessage() {
            return message;
        }
    }

    @Union
    @JsonbTypeInfo(key = "__typename", value = {
            @JsonbSubtype(alias = "Data", type = Data.class),
            @JsonbSubtype(alias = "Hidden", type = Hidden.class),
    })
    public interface DetailsResponse {
    }

    @Type("SuperHeroDetailsData")
    public static class Data implements DetailsResponse {
        String data;

        String getData() {
            return data;
        }
    }

    @Type("SuperHeroDetailsHidden")
    public static class Hidden implements DetailsResponse {
    }

    @GraphQLClientApi
    interface UnionApi {
        SuperHeroResponse find(String name);

        List<SuperHeroResponse> findAll(String name);

        List<DetailsResponse> details(String name);
    }

    @Test
    void shouldUnionFindSpiderMan() {
        fixture.returnsData("'find':{'__typename':'SuperHero','name':'Spider-Man'}");
        var api = fixture.build(UnionApi.class);

        var response = api.find("Spider-Man");

        then(fixture.query()).isEqualTo("query find($name: String) { find(name: $name){" +
                "__typename " +
                "... on SuperHero {name} " +
                "... on SuperHeroNotFound {message}} }");
        then(fixture.variables()).isEqualTo("{'name':'Spider-Man'}");
        then(response).isInstanceOf(SuperHero.class);
        then(((SuperHero) response).getName()).isEqualTo("Spider-Man");
    }

    @Test
    void shouldNotUnionFindFoo() {
        fixture.returnsData("'find':{'__typename':'SuperHeroNotFound', 'message':'There is no hero named Foo'}");
        var api = fixture.build(UnionApi.class);

        var response = api.find("Foo");

        then(fixture.query()).isEqualTo("query find($name: String) { find(name: $name){" +
                "__typename " +
                "... on SuperHero {name} " +
                "... on SuperHeroNotFound {message}} }");
        then(fixture.variables()).isEqualTo("{'name':'Foo'}");
        then(response).isInstanceOf(NotFound.class);
        then(((NotFound) response).getMessage()).isEqualTo("There is no hero named Foo");
    }

    @Test
    void shouldNotUnionFindSomethingUnexpected() {
        fixture.returnsData("'find':{'__typename':'UnexpectedType', 'detail':'You dont know this type'}");
        var api = fixture.build(UnionApi.class);

        var throwable = catchThrowable(() -> api.find("Expect the unexpected"));

        then(fixture.query()).isEqualTo("query find($name: String) { find(name: $name){" +
                "__typename " +
                "... on SuperHero {name} " +
                "... on SuperHeroNotFound {message}} }");
        then(fixture.variables()).isEqualTo("{'name':'Expect the unexpected'}");
        then(throwable).isInstanceOf(RuntimeException.class)
                .hasMessage("SRGQLDC035013: Cannot instantiate UnexpectedType: it is not declared as a @JsonbSubtype of "
                        + SuperHeroResponse.class.getName());
    }

    @Test
    void shouldUnionFindAll() {
        fixture.returnsData("'findAll':[" +
                "{'__typename':'SuperHero','name':'Spider-Man'}," +
                "{'__typename':'SuperHeroNotFound','message':'The Nobody'}" +
                "]");
        var api = fixture.build(UnionApi.class);

        var response = api.findAll("Spider-Man");

        then(fixture.query()).isEqualTo("query findAll($name: String) { findAll(name: $name){" +
                "__typename " +
                "... on SuperHero {name} " +
                "... on SuperHeroNotFound {message}} }");
        then(fixture.variables()).isEqualTo("{'name':'Spider-Man'}");
        then(response).hasSize(2);
        then(response.get(0)).isInstanceOf(SuperHero.class);
        then(((SuperHero) response.get(0)).getName()).isEqualTo("Spider-Man");
        then(response.get(1)).isInstanceOf(NotFound.class);
        then(((NotFound) response.get(1)).getMessage()).isEqualTo("The Nobody");
    }

    @Test
    void shouldSkipEmptyTypes() {
        fixture.returnsData("'details':[" +
                "{'__typename':'SuperHeroDetailsData','data':'Speed'}," +
                "{'__typename':'SuperHeroDetailsData','data':'Agility'}," +
                "{'__typename':'SuperHeroDetailsHidden'}" +
                "]");
        var api = fixture.build(UnionApi.class);

        var response = api.details("Spider-Man");

        then(fixture.query()).isEqualTo("query details($name: String) { details(name: $name){" +
                "__typename " +
                "... on SuperHeroDetailsData {data} } }");
        then(fixture.variables()).isEqualTo("{'name':'Spider-Man'}");
        then(response).hasSize(3);
        then(response.get(0)).isInstanceOf(Data.class);
        then(((Data) response.get(0)).getData()).isEqualTo("Speed");
        then(response.get(1)).isInstanceOf(Data.class);
        then(((Data) response.get(1)).getData()).isEqualTo("Agility");
        then(response.get(2)).isInstanceOf(Hidden.class);
    }

    private static final String HERO = "{'__typename':'SuperHero','name':'Spider-Man'}";
    private static final String UNKNOWN = "{'__typename':'UnexpectedType'}";

    static class Team {
        String name;
        SuperHeroResponse leader;
        List<SuperHeroResponse> members;
    }

    static class StrictTeam {
        @NonNull
        SuperHeroResponse leader;
    }

    @GraphQLClientApi
    interface UnknownSubtypeApi {
        SuperHeroResponse find();

        Optional<SuperHeroResponse> findOptional();

        ErrorOr<SuperHeroResponse> findErrorOr();

        TypesafeResponse<SuperHeroResponse> findResponse();

        List<SuperHeroResponse> list();

        Set<SuperHeroResponse> set();

        SuperHeroResponse[] array();

        List<List<SuperHeroResponse>> nestedList();

        List<Optional<SuperHeroResponse>> optionalList();

        List<ErrorOr<SuperHeroResponse>> errorOrList();

        List<Uni<SuperHeroResponse>> uniList();

        Map<String, SuperHeroResponse> map();

        Team team();

        StrictTeam strictTeam();
    }

    private UnknownSubtypeApi ignoringApi() {
        return fixture.builder().ignoreUnknownSubtypes(true).build(UnknownSubtypeApi.class);
    }

    private static void thenSpiderMan(Object actual) {
        then(actual).isInstanceOf(SuperHero.class);
        then(((SuperHero) actual).getName()).isEqualTo("Spider-Man");
    }

    @Test
    void shouldFailOnUnknownSubtypeInListByDefault() {
        fixture.returnsData("'list':[" + HERO + "," + UNKNOWN + "]");
        var api = fixture.build(UnknownSubtypeApi.class);

        var throwable = catchThrowable(api::list);

        then(throwable).hasMessageStartingWith("SRGQLDC035013: Cannot instantiate UnexpectedType");
    }

    @Test
    void shouldIgnoreUnknownSubtypeAsNull() {
        fixture.returnsData("'find':" + UNKNOWN);

        then(ignoringApi().find()).isNull();
    }

    @Test
    void shouldStillReadKnownSubtypeWhenIgnoringUnknown() {
        fixture.returnsData("'find':" + HERO);

        thenSpiderMan(ignoringApi().find());
    }

    @Test
    void shouldIgnoreUnknownSubtypeAsEmptyOptional() {
        fixture.returnsData("'findOptional':" + UNKNOWN);

        then(ignoringApi().findOptional()).isEmpty();
    }

    @Test
    void shouldIgnoreUnknownSubtypeInErrorOr() {
        fixture.returnsData("'findErrorOr':" + UNKNOWN);

        var response = ignoringApi().findErrorOr();

        then(response.hasErrors()).isFalse();
        then(response.get()).isNull();
    }

    @Test
    void shouldIgnoreUnknownSubtypeInTypesafeResponse() {
        fixture.withHeaders(Map.of());
        fixture.returnsData("'findResponse':" + UNKNOWN);

        var response = ignoringApi().findResponse();

        then(response.hasErrors()).isFalse();
        then(response.get()).isNull();
    }

    @Test
    void shouldLeaveUnknownSubtypeOutOfList() {
        fixture.returnsData("'list':[" + UNKNOWN + "," + HERO + "," + UNKNOWN + "]");

        var response = ignoringApi().list();

        then(response).hasSize(1);
        thenSpiderMan(response.get(0));
    }

    @Test
    void shouldLeaveUnknownSubtypeOutOfSet() {
        fixture.returnsData("'set':[" + UNKNOWN + "," + HERO + "]");

        var response = ignoringApi().set();

        then(response).hasSize(1);
        thenSpiderMan(response.iterator().next());
    }

    @Test
    void shouldLeaveUnknownSubtypeOutOfArray() {
        fixture.returnsData("'array':[" + UNKNOWN + "," + HERO + "]");

        var response = ignoringApi().array();

        then(response).hasSize(1);
        thenSpiderMan(response[0]);
    }

    @Test
    void shouldLeaveUnknownSubtypeOutOfNestedList() {
        fixture.returnsData("'nestedList':[[" + UNKNOWN + "],[" + HERO + "," + UNKNOWN + "]]");

        var response = ignoringApi().nestedList();

        then(response).hasSize(2);
        then(response.get(0)).isEmpty();
        then(response.get(1)).hasSize(1);
        thenSpiderMan(response.get(1).get(0));
    }

    @Test
    void shouldLeaveUnknownSubtypeOutOfListOfOptional() {
        fixture.returnsData("'optionalList':[" + UNKNOWN + "," + HERO + "]");

        var response = ignoringApi().optionalList();

        then(response).hasSize(1);
        thenSpiderMan(response.get(0).orElseThrow());
    }

    @Test
    void shouldLeaveUnknownSubtypeOutOfListOfErrorOr() {
        fixture.returnsData("'errorOrList':[" + UNKNOWN + "," + HERO + "]");

        var response = ignoringApi().errorOrList();

        then(response).hasSize(1);
        thenSpiderMan(response.get(0).get());
    }

    @Test
    void shouldKeepNullInListWhenIgnoringUnknownSubtypes() {
        fixture.returnsData("'list':[null," + UNKNOWN + "," + HERO + "]");

        var response = ignoringApi().list();

        then(response).hasSize(2);
        then(response.get(0)).isNull();
        thenSpiderMan(response.get(1));
    }

    @Test
    void shouldIgnoreUnknownSubtypeAsMapValue() {
        fixture.returnsData("'map':[{'key':'a','value':" + HERO + "},{'key':'b','value':" + UNKNOWN + "}]");

        var response = ignoringApi().map();

        then(response).hasSize(2);
        thenSpiderMan(response.get("a"));
        then(response.get("b")).isNull();
    }

    @Test
    void shouldIgnoreUnknownSubtypeInNestedFields() {
        fixture.returnsData("'team':{'name':'Avengers','leader':" + UNKNOWN + ",'members':[" + UNKNOWN + "," + HERO + "]}");

        var response = ignoringApi().team();

        then(response.name).isEqualTo("Avengers");
        then(response.leader).isNull();
        then(response.members).hasSize(1);
        thenSpiderMan(response.members.get(0));
    }

    @Test
    void shouldLeaveUnknownSubtypeOutOfListOfUni() {
        fixture.returnsData("'uniList':[" + UNKNOWN + "]");

        then(ignoringApi().uniList()).isEmpty();
    }

    @Test
    void shouldIgnoreUnknownSubtypeInNonNullField() {
        fixture.returnsData("'strictTeam':{'leader':" + UNKNOWN + "}");

        then(ignoringApi().strictTeam().leader).isNull();
    }

    @Test
    void shouldFailOnMissingTypename() {
        fixture.returnsData("'find':{'name':'Spider-Man'}");

        thenMissingTypename(catchThrowable(fixture.build(UnknownSubtypeApi.class)::find));
    }

    @Test
    void shouldFailOnMissingTypenameWhenIgnoringUnknownSubtypes() {
        fixture.returnsData("'list':[{'name':'Spider-Man'}]");

        thenMissingTypename(catchThrowable(ignoringApi()::list));
    }

    @Test
    void shouldFailOnNullTypenameWhenIgnoringUnknownSubtypes() {
        fixture.returnsData("'find':{'__typename':null}");

        thenMissingTypename(catchThrowable(ignoringApi()::find));
    }

    private static void thenMissingTypename(Throwable throwable) {
        then(throwable).isInstanceOf(InvalidResponseException.class)
                .hasMessageStartingWith("missing __typename for ");
    }
}
