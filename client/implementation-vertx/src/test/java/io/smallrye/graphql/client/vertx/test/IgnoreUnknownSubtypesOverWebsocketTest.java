package io.smallrye.graphql.client.vertx.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import jakarta.json.bind.annotation.JsonbSubtype;
import jakarta.json.bind.annotation.JsonbTypeInfo;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.smallrye.graphql.api.Subscription;
import io.smallrye.graphql.api.Union;
import io.smallrye.graphql.client.InvalidResponseException;
import io.smallrye.graphql.client.typesafe.api.ErrorOr;
import io.smallrye.graphql.client.typesafe.api.GraphQLClientApi;
import io.smallrye.graphql.client.vertx.typesafe.VertxTypesafeGraphQLClientBuilder;
import io.smallrye.graphql.client.websocket.WebsocketSubprotocol;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpServer;
import io.vertx.core.http.HttpServerOptions;
import io.vertx.core.http.ServerWebSocket;
import io.vertx.core.json.JsonObject;

public class IgnoreUnknownSubtypesOverWebsocketTest {
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final String UNKNOWN = "{'__typename':'UnexpectedType'}";

    @Union
    @JsonbTypeInfo(key = "__typename", value = @JsonbSubtype(alias = "SuperHero", type = SuperHero.class))
    public interface SuperHeroResponse {
    }

    public static class SuperHero implements SuperHeroResponse {
        String name;
    }

    @GraphQLClientApi
    public interface Api {
        Uni<SuperHeroResponse> find();

        @Subscription
        Multi<SuperHeroResponse> events();

        @Subscription
        Multi<ErrorOr<SuperHeroResponse>> errorOrEvents();
    }

    private Vertx vertx;
    private HttpServer server;
    private volatile List<String> payloads;

    @BeforeEach
    void startServer() throws Exception {
        vertx = Vertx.vertx();
        server = vertx.createHttpServer(new HttpServerOptions()
                .setHost("localhost")
                .addWebSocketSubProtocol("graphql-transport-ws"));
        server.webSocketHandler(socket -> socket.textMessageHandler(message -> reply(socket, new JsonObject(message))));
        server.listen(0).await(10, TimeUnit.SECONDS);
    }

    @AfterEach
    void stopServer() throws Exception {
        vertx.close().await(10, TimeUnit.SECONDS);
    }

    private void reply(ServerWebSocket socket, JsonObject message) {
        if ("connection_init".equals(message.getString("type"))) {
            socket.writeTextMessage("{\"type\":\"connection_ack\"}");
        } else if ("subscribe".equals(message.getString("type"))) {
            String id = message.getString("id");
            for (String payload : payloads) {
                socket.writeTextMessage("{\"type\":\"next\",\"id\":\"" + id + "\",\"payload\":{\"data\":{"
                        + payload.replace('\'', '"') + "}}}");
            }
            socket.writeTextMessage("{\"type\":\"complete\",\"id\":\"" + id + "\"}");
        }
    }

    private Api api(boolean ignoreUnknownSubtypes) {
        return new VertxTypesafeGraphQLClientBuilder()
                .vertx(vertx)
                .endpoint("http://localhost:" + server.actualPort())
                .subprotocols(WebsocketSubprotocol.GRAPHQL_TRANSPORT_WS)
                .executeSingleOperationsOverWebsocket(true)
                .ignoreUnknownSubtypes(ignoreUnknownSubtypes)
                .build(Api.class);
    }

    private static String hero(String name) {
        return "{'__typename':'SuperHero','name':'" + name + "'}";
    }

    @Test
    void shouldSkipUnknownSubtypeInSubscription() {
        payloads = List.of("'events':" + hero("Spider-Man"), "'events':" + UNKNOWN, "'events':" + hero("Iron Man"));

        List<SuperHeroResponse> events = api(true).events().collect().asList().await().atMost(TIMEOUT);

        assertEquals(List.of("Spider-Man", "Iron Man"),
                events.stream().map(event -> ((SuperHero) event).name).toList());
    }

    @Test
    void shouldSkipUnknownSubtypeInSubscriptionOfErrorOr() {
        payloads = List.of("'errorOrEvents':" + UNKNOWN, "'errorOrEvents':" + hero("Iron Man"));

        List<ErrorOr<SuperHeroResponse>> events = api(true).errorOrEvents().collect().asList().await().atMost(TIMEOUT);

        assertEquals(1, events.size());
        assertEquals("Iron Man", ((SuperHero) events.get(0).get()).name);
    }

    @Test
    void shouldFailOnUnknownSubtypeInSubscriptionByDefault() {
        payloads = List.of("'events':" + UNKNOWN);

        var result = api(false).events().collect().asList();

        var throwable = assertThrows(RuntimeException.class, () -> result.await().atMost(TIMEOUT));
        assertEquals("SRGQLDC035013: Cannot instantiate UnexpectedType: it is not declared as a @JsonbSubtype of "
                + SuperHeroResponse.class.getName(), throwable.getMessage());
    }

    @Test
    void shouldStillFailOnNullEventWhenIgnoringUnknownSubtypes() {
        payloads = List.of("'events':null");

        var result = api(true).events().collect().asList();

        assertThrows(InvalidResponseException.class, () -> result.await().atMost(TIMEOUT));
    }

    @Test
    void shouldIgnoreUnknownSubtypeAsNullInSingleOperation() {
        payloads = List.of("'find':" + UNKNOWN);

        assertNull(api(true).find().await().atMost(TIMEOUT));
    }
}
