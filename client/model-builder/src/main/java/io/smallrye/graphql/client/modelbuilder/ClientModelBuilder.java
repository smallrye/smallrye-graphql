package io.smallrye.graphql.client.modelbuilder;

import static io.smallrye.graphql.client.modelbuilder.Annotations.GRAPHQL_CLIENT_API;
import static io.smallrye.graphql.client.modelbuilder.Annotations.NAME;
import static io.smallrye.graphql.client.modelbuilder.Annotations.NAMESPACE;
import static io.smallrye.graphql.client.modelbuilder.ScanningContext.getIndex;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.jboss.jandex.AnnotationInstance;
import org.jboss.jandex.ClassInfo;
import org.jboss.jandex.DotName;
import org.jboss.jandex.IndexView;
import org.jboss.jandex.MethodInfo;
import org.jboss.logging.Logger;

import io.smallrye.graphql.client.model.ClientModel;
import io.smallrye.graphql.client.model.ClientModels;
import io.smallrye.graphql.client.modelbuilder.helper.OperationModel;

/**
 * Builder class for generating client models from Jandex index.
 * It scans for classes annotated with {@link Annotations#GRAPHQL_CLIENT_API} and generates client models based on the annotated
 * methods.
 *
 * @author mskacelik
 */
public class ClientModelBuilder {
    private static final Logger LOG = Logger.getLogger(ClientModelBuilder.class.getName());

    /**
     * Builds the client models from the given Jandex index.
     *
     * @param index The Jandex index containing class information.
     * @return The generated client models.
     */
    public static ClientModels build(IndexView index) {
        ScanningContext.register(index);

        return new ClientModelBuilder().generateClientModels();
    }

    private ClientModelBuilder() {
    }

    /**
     * Generates the client models by scanning classes annotated with {@link Annotations#GRAPHQL_CLIENT_API}.
     *
     * @return The generated client models.
     */
    private ClientModels generateClientModels() {
        ClientModels clientModels = new ClientModels();
        Map<String, ClientModel> clientModelMap = new HashMap<>();

        // Get all the @GraphQLClientApi annotations
        Collection<AnnotationInstance> graphQLApiAnnotations = getIndex()
                .getAnnotations(GRAPHQL_CLIENT_API);

        validateNamespaceAnnotations(graphQLApiAnnotations);

        graphQLApiAnnotations.forEach(graphQLApiAnnotation -> {
            ClientModel operationMap = new ClientModel();
            ClassInfo apiClass = graphQLApiAnnotation.target().asClass();
            List<MethodInfo> methods = getAllMethodsIncludingFromSuperClasses(apiClass);
            methods.forEach(method -> {
                // the methods of the class itself come first, so a method that it overrides is not built at all
                operationMap.getOperationMap().computeIfAbsent(OperationModel.of(method).getMethodKey(), key -> {
                    String query = new QueryBuilder(method).build();
                    LOG.debugf("[%s] – Query created: %s", apiClass.name().toString(), query);
                    return query;
                });
            });
            clientModelMap.put(
                    (graphQLApiAnnotation.value("configKey") == null) ? apiClass.name().toString()
                            : graphQLApiAnnotation.value("configKey").asString(),
                    operationMap);
        });
        clientModels.setClientModelMap(clientModelMap);
        return clientModels;
    }

    private void validateNamespaceAnnotations(Collection<AnnotationInstance> graphQLApiAnnotations) {
        List<String> errorInterfaces = graphQLApiAnnotations.stream()
                .map(annotation -> annotation.target().asClass())
                .filter(classInfo -> classInfo.hasDeclaredAnnotation(NAMESPACE) && classInfo.hasDeclaredAnnotation(NAME))
                .map(classInfo -> classInfo.name().toString())
                .collect(Collectors.toList());
        if (!errorInterfaces.isEmpty()) {
            throw new RuntimeException("You can only use one of the annotations - @Name or @Namespace " +
                    "over the GraphQLClientApi interface. Please, fix the following interfaces: " +
                    String.join(", ", errorInterfaces));
        }
    }

    /**
     * Retrieves all methods, including those from superclasses (interfaces).
     *
     * @param classInfo The ClassInfo for which methods are retrieved.
     * @return The list of MethodInfo objects representing all methods.
     */
    private List<MethodInfo> getAllMethodsIncludingFromSuperClasses(ClassInfo classInfo) {
        List<MethodInfo> methods = new ArrayList<>();
        classInfo.methods().stream().filter(methodInfo -> !methodInfo.isSynthetic()).forEach(methods::add);
        List<DotName> interfaceNames = classInfo.interfaceNames();
        interfaceNames.forEach(interfaceName -> {
            List<MethodInfo> parentMethods = getAllMethodsIncludingFromSuperClasses(getIndex().getClassByName(interfaceName));
            methods.addAll(parentMethods);
        });

        return methods;
    }
}
