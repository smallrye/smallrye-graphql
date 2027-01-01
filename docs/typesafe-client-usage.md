#  Java code-first type-safe GraphQL Client API

A Java code-first type-safe GraphQL Client API suggestion for
[Microprofile GraphQL Issue
\#185](https://github.com/eclipse/microprofile-graphql/issues/185).

## Basic Usage
      
Creating the client-side counterpart of the GraphQL API:

```java
--8<-- "docs/snippets/examples/typesafeclient/SuperHeroesApi.java"
```

A model class:

```java
--8<-- "docs/snippets/examples/typesafeclient/SuperHero.java"
```

Injecting the client using CDI and using it:

```java
--8<-- "docs/snippets/examples/typesafeclient/MyClientUsage.java"
```

-   The default request type is `query`. To make it a mutation, annotate
    it `@Mutation`. The parameter name is only available if you compile
    the source with the `-parameters` option. Otherwise, you’ll have to
    annotate all parameters with `@Name`.

The example above uses CDI, e.g. when you are in a MicroProfile or
Jakarta EE environment. If you are in an environment without CDI
support, you need to instantiate the API interface by using the builder:

``` java
SuperHeroesApi api = TypesafeGraphQLClientBuilder.newBuilder().build(SuperHeroesApi.class);
```

The basic idea of the Java code-first approach is to start by
writing the DTOs and query/mutation methods as you need them in your
client. This ensures that you don’t request fields that you don’t need;
the thinking is inspired by [Consumer Driven
Contracts](https://martinfowler.com/articles/consumerDrivenContracts.html).


If the server uses names different from yours, you can use annotations to do a mapping:


### Name Mapping / Aliases

If the server defines a different field or parameter name, annotate it
with `@Name`. If the server defines a different query name, annotate the
method as, e.g., `@Query("findHeroesCurrentlyLocatedIn")`.

The value of `@Name` has to be a valid GraphQL name, i.e. it can contain only letters, digits, and underscores, and it
can't start with a digit. The client throws an exception for anything else, e.g. `@Name("members(active: true)")`; use
[`@ConstantParameter`](#constantparameter) to set an argument. The names of [headers](typesafe-client-headers.md) are not
restricted by this rule.

By renaming methods, you can also define several variations of the same
request but using different return types or parameters. E.g.:

``` java
public interface SuperHeroesApi {
    SuperHero findHeroByName(String name); 

    @Query("findHeroByName")
    SuperHeroWithTeams findHeroWithTeamsByName(String name); 
}
```

-   The `SuperHero` class has no team affiliations (for this example).

-   The `SuperHeroWithTeams` class has a `List<Team> teamAffiliations`
    field. The actual query name is still `findHeroByName`. The `Team`
    class doesn’t contain the members to break recursion.

If you rename a field or method, the real field or method name will be
used as an alias, so you can select the same data twice (see `` and ``
below).

### Configuration

If the endpoint is always the same, e.g. a public API of a cloud
service, you can add the URL to your API annotation, e.g.:

``` java
@GraphQLClientApi(endpoint = "https://superheroes.org/graphql")
interface SuperHeroesApi {
}
```

When instantiating the API with the builder, you can set (or overwrite)
the endpoint there:

``` java
SuperHeroesApi api = TypesafeGraphQLClientBuilder.newBuilder()
    .endpoint("https://superheroes.org/graphql")
    .build(SuperHeroesApi.class);
```

Commonly you’ll need different endpoints, e.g. when you need one
endpoint for your production system, but a different endpoint for your
test system. Simply use [MicroProfile
Config](https://download.eclipse.org/microprofile/microprofile-config-1.4/microprofile-config-spec.html)
to set the endpoint; similar to the [MicroProfile Rest
Client](https://download.eclipse.org/microprofile/microprofile-rest-client-1.4.1/microprofile-rest-client-1.4.1.html),
the key for the endpoint is the fully qualified name of the API
interface, plus `/mp-graphql/url`, e.g.:

``` properties
org.superheroes.SuperHeroesApi/mp-graphql/url=https://superheroes.org/graphql
```

If you want to use a different key, set the base config key on the
annotation `@GraphQLClientApi(configKey = "superheroes")`; then use this
key for the endpoint `superheroes/mp-graphql/url`.

When using the builder, you can override the config key as well:
`TypesafeGraphQLClientBuilder.newBuilder().configKey("superheroes")`.

### NestedParameter

Some APIs require parameters beyond the root level, e.g. for filtering
or paginating nested lists. Say you have a schema like this:

``` graphql
type Query {
    team(name: String!): Team!
}

type Team {
    members(first: Int!): [SuperHero!]!
}
```

To pass the parameter to the nested field/method, annotate it as
`@NestedParameter`, e.g.:

``` java
@GraphQLClientApi
interface TeamsApi {
    Team team(String name, @NestedParameter("members") int first);
}
```

The value of the `@NestedParameter` annotation is the dot-delimited path
to the nested field/method that the value should be added to. It uses the
names of the Java fields, also if they are renamed with `@Name`. The client
throws an exception if a path doesn't match any field.

Example of server code
```java
@GraphQLApi
public class RoleApi {
    @Query
    public List<Role> findAllRolesByUserId(@NonNull UUID userId) {
        // return roles
    }

    public List<Permission> permission(@Source Roles role, @DefaultValue("5") int limit) {
        // return permissions, based on roles
    }

    public List<PermissionType> permissionType(@Source Permission permission, @DefaultValue("5") int limit) {
        // return permissionType, based on permission
    }
}
```

Query looks like
```
query {
  findAllRolesByUserId(userId: ...) {
    id
    permission(limit: 2) {
      id
      permissionType(limit: 3) {
        id
      }
    }
  }
}
```

On the client side, you can declare the following code:
```java
public record PermissionType(Long id) {
}

public record Permission(Long id, List<PermissionType> permissionType) {
}

public record Role(UUID id, List<Permission> permission) {
}

@GraphQLClientApi
public interface ApiClient {
    List<Role> findAllRolesByUserId(
            UUID userId,
            @NestedParameter("permission") @Name("limit") int permissionLimit,
            @NestedParameter("permission.permissionType") @Name("limit") int permissionTypeLimit
    );
}
```

### ConstantParameter

If an argument always has the same value, set it with `@ConstantParameter` on the method, so the callers don't have to
pass it, e.g.:

``` java
@GraphQLClientApi
interface TeamsApi {
    @ConstantParameter(name = "members.active", value = "true")
    @ConstantParameter(name = "members.roles", value = "[LEADER, SIDEKICK]")
    Team team(String name);
}
```

The query looks like this:

``` graphql
query team($name: String) {
    team(name: $name) {
        members(active: true, roles: [LEADER, SIDEKICK]) {
            name
        }
    }
}
```

The `name` is the dot-delimited path to the nested field, as for `@NestedParameter`, followed by the name of the
argument. Without a dot, it is an argument of the operation itself.

The `value` is a GraphQL literal that is written into the query as it is, so a string needs its own quotes:
`value = "\"Earth\""`.

You can use `@ConstantParameter` and `@NestedParameter` for different arguments of the same field. The client throws an
exception if an argument is set twice, or if the path doesn't match any field.

## Namespaces

There are several ways to work with namespaces in a type-safe client:
1. Using `@Namespace`
2. Using `@Name` (deprecated)

> [NOTE] You can only use one of the annotations - `@Name` or `@Namespace` on a `GraphClientQLApi` interface.

### Using @Namespace annotation

The `@Namespace` annotation accepts an array of strings specifying the nesting levels of the namespace.
This flexible approach allows you to create namespaces with any desired level of nesting, combining different levels as needed.

If the remote GraphQL API has the following schema:
```
"Query root"
type Query {
  admin: AdminQuery
}

type AdminQuery {
  users: AdminUsersQuery
}

type AdminUsersQuery {
  findAll: User
}

type User {
  id: BigInteger
  [...]
}
```

While declaring the following interface:
```java
@Namespace({"admin", "users"})
@GraphQLClientApi
public interface UsersClient {
    List<User> findAll();
}
```

Its outcome will be the following GraphQL query:
```
query AminUsersFindAll {
  admin {
    users {
      findAll {
        id
      }
    }
  }
}
```

### Using @Name (deprecated)
> [NOTE] This feature may be removed in the future.

The `@Name` annotation functions similarly to `@Namespace`, but it is limited to a single nesting level.
```
query {
    users {
        findAll {
         ...
        }
    }
}
```

```java
@Name("users")
@GraphQLClientApi
public interface ApiClient {
    List<User> findAll();
}
```
