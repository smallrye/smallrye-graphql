package io.smallrye.graphql.execution.datafetcher.helper;

import static io.smallrye.graphql.SmallRyeGraphQLServerLogging.log;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;

import graphql.execution.ValuesResolver;
import graphql.schema.DataFetchingEnvironment;
import graphql.schema.GraphQLArgument;
import graphql.schema.GraphQLScalarType;
import io.smallrye.graphql.execution.Classes;
import io.smallrye.graphql.json.InputFieldsInfo;
import io.smallrye.graphql.json.JacksonCreator;
import io.smallrye.graphql.json.NumericInputField;
import io.smallrye.graphql.scalar.GraphQLScalarTypes;
import io.smallrye.graphql.schema.model.AdaptWith;
import io.smallrye.graphql.schema.model.Argument;
import io.smallrye.graphql.schema.model.Field;
import io.smallrye.graphql.schema.model.Operation;
import io.smallrye.graphql.schema.model.Reference;
import io.smallrye.graphql.schema.model.ReferenceType;
import io.smallrye.graphql.transformation.AbstractDataFetcherException;
import io.smallrye.graphql.transformation.NumberTransformer;
import io.smallrye.graphql.transformation.TransformException;
import io.smallrye.graphql.transformation.Transformer;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Help with the arguments when doing reflection calls
 *
 * Here we need to transform (if needed) the arguments, and then make sure we
 * get the in the correct class type as expected by the method we want to call.
 *
 * @author Phillip Kruger (phillip.kruger@redhat.com)
 */
public class ArgumentHelper extends AbstractHelper {

    private final List<Argument> arguments;

    /**
     * We need the modeled arguments to create the correct values
     *
     * @param arguments the arguments
     *
     */
    public ArgumentHelper(List<Argument> arguments) {
        this.arguments = arguments;
    }

    /**
     * This gets a list of arguments that we need to all the method.
     * We need to make sure the arguments is in the correct class type and, if needed, transformed
     *
     * @param dfe the Data Fetching Environment from graphql-java
     *
     * @return a (ordered) List of all argument values
     * @throws io.smallrye.graphql.transformation.AbstractDataFetcherException
     */
    public List<Object> getArguments(DataFetchingEnvironment dfe) throws AbstractDataFetcherException {
        return getArguments(dfe, false);
    }

    public List<Object> getArguments(DataFetchingEnvironment dfe, boolean excludeSource) throws AbstractDataFetcherException {
        List<Object> argumentObjects = new LinkedList<>();
        for (Argument argument : arguments) {
            if (!argument.isSourceArgument() || !excludeSource) {
                Object argumentValue = getArgument(dfe, argument);
                argumentObjects.add(argumentValue);
            }
        }
        return argumentObjects;
    }

    /**
     * Get one argument.
     *
     * As with above this argument needs to be transformed and in the correct class type
     *
     * @param dfe the Data Fetching Environment from graphql-java
     * @param argument the argument (as created while building the model)
     * @return the value of the argument
     */
    private Object getArgument(DataFetchingEnvironment dfe, Argument argument) throws AbstractDataFetcherException {
        // If this is a source argument, just return the source. The source does
        // not need transformation and would already be in the correct class type
        if (argument.isSourceArgument()) {
            Object source = dfe.getSource();
            if (source != null) {
                return source;
            }
        }

        // Else, get the argument value as if is from graphql-java
        // graphql-java will also populate the value with the default value if needed.
        Object argumentValueFromGraphQLJava = dfe.getArgument(argument.getName());

        // return null if the value is null
        if (argumentValueFromGraphQLJava == null) {
            if (argument.hasWrapper() && argument.getWrapper().isOptional()) {
                return Optional.empty();
            }
            // A primitive can not be null, so an explicit null falls back to the default value
            if (!argument.hasWrapper() && argument.hasDefaultValue()
                    && Classes.isPrimitive(argument.getReference().getClassName())) {
                GraphQLArgument graphQLArgument = dfe.getFieldDefinition().getArgument(argument.getName());
                Object defaultValue = ValuesResolver.valueToInternalValue(graphQLArgument.getArgumentDefaultValue(),
                        graphQLArgument.getType(), dfe.getGraphQlContext(), dfe.getLocale());
                return transformOrAdapt(defaultValue, argument, dfe);
            }
            String type = argument.getReference().getClassName();
            if (type.equals(OptionalInt.class.getName())) {
                return OptionalInt.empty();
            } else if (type.equals(OptionalLong.class.getName())) {
                return OptionalLong.empty();
            } else if (type.equals(OptionalDouble.class.getName())) {
                return OptionalDouble.empty();
            }
            return null;
        }

        // wrap in optional if the argument is optional
        if (argument.hasWrapper() && argument.getWrapper().isOptional()) {
            argumentValueFromGraphQLJava = Optional.of(argumentValueFromGraphQLJava);
        }

        return transformOrAdapt(argumentValueFromGraphQLJava, argument, dfe);
    }

    /**
     * By now this is a 'leaf' value, i.e not a collection of array, so we just transform if needed.
     * the result might be in the wrong format.
     *
     * @param argumentValue the value to transform
     * @param field the field as created while scanning
     * @return transformed value
     */
    @Override
    Object singleTransform(Object argumentValue, Field field) throws AbstractDataFetcherException {
        if (!shouldTransform(field)) {
            return argumentValue;
        } else {
            return transformInput(field, argumentValue);
        }
    }

    /**
     * By now this is a 'leaf' value, i.e not a collection of array, so we just adapt if needed.
     *
     * @param argumentValue the value to map
     * @param field the field as created while scanning
     * @return mapped value
     */
    @Override
    Object singleAdapting(Object argumentValue, Field field, DataFetchingEnvironment dfe) throws AbstractDataFetcherException {
        if (argumentValue == null) {
            return null;
        }

        if (shouldAdaptWith(field)) {
            return adaptInputWith(field, argumentValue, dfe);
        } else if (shouldAdaptTo(field)) {
            return adaptInputTo(field, argumentValue);
        } else if (field.hasWrapper() && field.getWrapper().isMap()) {
            return defaultAdaptMap(field, argumentValue, dfe);
        }
        // Fall back to the original value
        return argumentValue;
    }

    private Object adaptInputTo(Field field, Object object) {
        String methodName = getCreateMethodName(field);
        if (methodName != null && !methodName.isEmpty()) {
            Class<?> mappingClass = classloadingService.loadClass(field.getReference().getClassName());
            try {
                if (methodName.equals(CONSTRUCTOR_METHOD_NAME)) {
                    // Try with contructor
                    Constructor<?> constructor = mappingClass.getConstructor(object.getClass());
                    return constructor.newInstance(object);

                } else {
                    // Try with method
                    Method method = mappingClass.getMethod(methodName, object.getClass());
                    if (Modifier.isStatic(method.getModifiers())) {
                        Object instance = method.invoke(null, object);
                        return instance;
                    } else { // We need an instance, so assuming a public no-arg contructor
                        Constructor<?> constructor = mappingClass.getConstructor();
                        Object instance = constructor.newInstance();
                        method.invoke(instance, object);
                        return instance;
                    }
                }
            } catch (NoSuchMethodException | SecurityException | InstantiationException | IllegalAccessException
                    | IllegalArgumentException | InvocationTargetException ex) {
                throw new RuntimeException(ex);
            }
        }
        return object;
    }

    private Object defaultAdaptMap(Field field, Object argumentValue, DataFetchingEnvironment dfe)
            throws AbstractDataFetcherException {
        Set providedSet = (Set) argumentValue;
        Set adaptInnerSet = (Set) recursiveAdapting(providedSet, mapAdapter.getAdaptedField(field), dfe);
        return mapAdapter.from(adaptInnerSet, field);
    }

    private Object adaptInputWith(Field field, Object argumentValue, DataFetchingEnvironment dfe)
            throws TransformException, AbstractDataFetcherException {
        if (argumentValue == null) {
            return null;
        }

        if (field.isAdaptingWith()) {
            AdaptWith adaptWith = field.getAdaptWith();
            ReflectionInvoker reflectionInvoker = getReflectionInvokerForInput(adaptWith);

            if (Map.class.isAssignableFrom(argumentValue.getClass())) {
                argumentValue = correctComplexObjectFromMap((Map) argumentValue, field, dfe);
            }

            try {
                argumentValue = coerceToParameterType(argumentValue, reflectionInvoker.getMethod());
                Object adaptedObject = reflectionInvoker.invoke(argumentValue);
                return adaptedObject;
            } catch (Exception ex) {
                log.transformError(ex);
                throw new TransformException(ex, field, argumentValue);
            }
        }
        return argumentValue;
    }

    private static Object coerceToParameterType(Object value, java.lang.reflect.Method method) {
        if (value == null || method == null || method.getParameterCount() == 0) {
            return value;
        }
        Class<?> expected = method.getParameterTypes()[0];
        if (expected.isInstance(value)) {
            return value;
        }
        if (value instanceof Number) {
            Number num = (Number) value;
            if (expected == Long.class || expected == long.class) {
                return NumberTransformer.longValueExact(num);
            } else if (expected == Integer.class || expected == int.class) {
                return NumberTransformer.intValueExact(num);
            } else if (expected == Short.class || expected == short.class) {
                return NumberTransformer.shortValueExact(num);
            } else if (expected == Byte.class || expected == byte.class) {
                return NumberTransformer.byteValueExact(num);
            } else if (expected == Double.class || expected == double.class) {
                return NumberTransformer.doubleValueFinite(num);
            } else if (expected == Float.class || expected == float.class) {
                return NumberTransformer.floatValueFinite(num);
            }
        }
        if (expected == String.class) {
            return value.toString();
        }
        return value;
    }

    private Object transformInput(Field field, Object object) throws AbstractDataFetcherException {
        if (object == null) {
            return null;
        }
        if (!shouldTransform(field)) {
            return object;
        }

        try {
            Transformer transformer = super.getTransformer(field);
            if (transformer == null) {
                return object;
            }
            return transformer.in(object);
        } catch (Exception e) {
            throw new TransformException(e, field, object);
        }
    }

    private String getCreateMethodName(Field field) {
        if (field.getReference().isAdaptingTo()) {
            return field.getReference().getAdaptTo().getDeserializeMethod();
        } else if (field.isAdaptingTo()) {
            return field.getAdaptTo().getDeserializeMethod();
        }
        return null;
    }

    /**
     * Here we have the potential transformed input and just need to
     * get the correct type
     *
     * @param fieldValue the input from graphql-java, potentially transformed
     * @param field the field as created while scanning
     * @param dfe DataFetchingEnvironment from graphql-java
     * @return the value to use in the method call
     * @throws io.smallrye.graphql.transformation.AbstractDataFetcherException
     */
    @Override
    protected Object afterRecursiveTransform(Object fieldValue, Field field, DataFetchingEnvironment dfe)
            throws AbstractDataFetcherException {
        String expectedType = field.getReference().getClassName();
        String receivedType = fieldValue.getClass().getName();

        // No need to do anything, everyting is already correct
        if (expectedType.equals(receivedType)) {
            return fieldValue;
        } else if (Classes.isPrimitiveOf(expectedType, receivedType)) {
            //expected is a primitive, we got the wrapper
            return fieldValue;
        } else if (expectedType.equals("java.util.Calendar") &&
                receivedType.equals("java.util.GregorianCalendar")) {
            // special case since in the CalendarTransformer#in it creates 'java.util.GregorianCalendar' object
            // if the argument is type of 'java.util.Calendar'
            return fieldValue;
        } else if (field.getReference().getType().equals(ReferenceType.ENUM)) {
            Class<?> enumClass = classloadingService.loadClass(field.getReference().getClassName());
            return Enum.valueOf((Class<Enum>) enumClass, fieldValue.toString());
        } else {
            return correctObjectClass(fieldValue, field, dfe);
        }
    }

    /**
     * Here we create a Object from the input.
     * This can be a complex POJO input, or a default value set by graphql-java or a Scalar (that is not a primitive, like Date)
     *
     * @param argumentValue the argument from graphql-java
     * @param field the field as created while scanning
     * @return the return value
     */
    private Object correctObjectClass(Object argumentValue, Field field, DataFetchingEnvironment dfe)
            throws AbstractDataFetcherException {
        String receivedClassName = argumentValue.getClass().getName();

        if (Map.class.isAssignableFrom(argumentValue.getClass())
                && isJacksonJsonNodeType(field.getReference().getClassName())) {
            return JacksonCreator.getObjectMapper().valueToTree(argumentValue);
        } else if (Map.class.isAssignableFrom(argumentValue.getClass())) {
            return correctComplexObjectFromMap((Map) argumentValue, field, dfe);
        } else if (receivedClassName.equals(String.class.getName())) {
            // Edge case for ObjectId: If the field is of type org.bson.types.ObjectId, return the argument value.
            // We need to handle ObjectId separately to avoid JSON-B calling its no-arg constructor, which would
            // generate a new, random ID. By returning the argument value as is, we preserve the original ObjectId.
            if (field.getReference().getClassName().equals("org.bson.types.ObjectId")) {
                return argumentValue;
            }
            // We got a String, but not expecting one. Lets bind to Pojo with JsonB
            // This happens with @DefaultValue and Transformable (Passthrough) Scalars
            return correctComplexObjectFromJsonString(argumentValue.toString(), field);
        } else if (GraphQLScalarTypes.isGraphQLScalarType(field.getReference().getClassName())) {
            GraphQLScalarType scalar = GraphQLScalarTypes.getScalarByClassName(field.getReference().getClassName());
            return scalar.getCoercing().parseLiteral(argumentValue);
        } else {
            log.dontKnowHoToHandleArgument(argumentValue.getClass().getName(), field.getMethodName());
        }
        return argumentValue;
    }

    /**
     * If we got a map from graphql-java, this is a complex pojo input object
     *
     * We need to create a object from this using JsonB.
     * We also need to handle transformation of fields that is on this complex type.
     *
     * The transformation with JsonB annotation will happen when binding, and the transformation
     * with non-jsonb annotatin will happen when we create a json string from the map.
     *
     * @param m the map from graphql-java
     * @param field the field as created while scanning
     * @return a java object of this type.
     */
    private static boolean isJacksonJsonNodeType(String className) {
        return "tools.jackson.databind.JsonNode".equals(className)
                || "tools.jackson.databind.node.ObjectNode".equals(className)
                || "tools.jackson.databind.node.ArrayNode".equals(className);
    }

    private Object correctComplexObjectFromMap(Map m, Field field, DataFetchingEnvironment dfe)
            throws AbstractDataFetcherException {
        String className = field.getReference().getClassName();
        validateNumericInputFields(m, className);
        Map<String, Object> targetValues = removeTargetValues(m, className);

        // Let's see if there are any fields that needs transformation or adaption
        if (InputFieldsInfo.hasTransformationFields(className)) {
            Map<String, Field> transformationFields = InputFieldsInfo.getTransformationFields(className);

            for (Map.Entry<String, Field> entry : transformationFields.entrySet()) {
                String fieldName = entry.getKey();
                if (m.containsKey(fieldName)) {
                    Object valueThatShouldTransform = m.get(fieldName);
                    Field fieldThatShouldTransform = entry.getValue();
                    valueThatShouldTransform = super.recursiveTransform(valueThatShouldTransform, fieldThatShouldTransform,
                            dfe);
                    m.put(fieldName, valueThatShouldTransform);
                }
            }
        }

        // Let's see if there are any fields that needs adapting
        if (InputFieldsInfo.hasAdaptToFields(className)) {
            Map<String, Field> mappingFields = InputFieldsInfo.getAdaptToFields(className);

            for (Map.Entry<String, Field> entry : mappingFields.entrySet()) {
                String fieldName = entry.getKey();
                if (m.containsKey(fieldName)) {
                    Object valueThatShouldMap = m.get(fieldName);
                    Field fieldThatShouldMap = entry.getValue();
                    valueThatShouldMap = super.recursiveAdapting(valueThatShouldMap, fieldThatShouldMap, dfe);
                    m.put(fieldName, valueThatShouldMap);
                }
            }
        }

        // Save adapted map fields to set them after JSON round-trip.
        // Complex-keyed maps can't survive JSON serialization because Jackson
        // serializes Map keys using toString(), losing the original key data.
        Map<String, Object> deferredMapFields = new HashMap<>();

        if (InputFieldsInfo.hasAdaptWithFields(className)) {
            Map<String, Field> adaptingFields = InputFieldsInfo.getAdaptWithFields(className);
            boolean isRecord = classloadingService.loadClass(className).isRecord();

            for (Map.Entry<String, Field> entry : adaptingFields.entrySet()) {
                String fieldName = entry.getKey();
                if (m.containsKey(fieldName)) {
                    Object valueThatShouldAdapt = m.get(fieldName);
                    Field fieldThatShouldAdapt = entry.getValue();
                    Object valueThatAdapted = super.recursiveAdapting(valueThatShouldAdapt, fieldThatShouldAdapt, dfe);
                    if (fieldThatShouldAdapt.hasWrapper() && fieldThatShouldAdapt.getWrapper().isMap()) {
                        // Defer map fields: set the real value aside to apply after the JSON
                        // round-trip, so Jackson doesn't try to serialize complex map keys via
                        // toString(). For a record, leave an empty map in its place instead of
                        // removing the field outright: the canonical constructor already runs once
                        // during that round-trip, and a null argument there would fail a compact
                        // constructor that rejects or copies a null map, before
                        // applyDeferredMapFieldsToRecord gets a chance to substitute the real value.
                        deferredMapFields.put(fieldThatShouldAdapt.getPropertyName(), valueThatAdapted);
                        if (isRecord) {
                            m.put(fieldName, Collections.emptyMap());
                        } else {
                            m.remove(fieldName);
                        }
                    } else {
                        m.put(fieldName, valueThatAdapted);
                    }
                }
            }
        }

        // make sure all fields required by creator-method are set
        m = includeNullCreatorParameters(m, field);

        // Create a valid jsonString from a map
        try {
            String jsonString = JacksonCreator.getObjectMapper(className).writeValueAsString(m);
            Object result = correctComplexObjectFromJsonString(jsonString, field);

            if (!deferredMapFields.isEmpty()) {
                result = applyDeferredMapFields(result, deferredMapFields);
            }

            return invokeTargetFields(result, className, targetValues, dfe);
        } catch (JacksonException e) {
            throw new TransformException(e, field, m);
        }
    }

    private Map<String, Object> removeTargetValues(Map m, String className) {
        Map<String, Object> targetValues = new HashMap<>();
        if (InputFieldsInfo.hasTargetFields(className)) {
            for (String targetFieldName : InputFieldsInfo.getTargetFields(className).keySet()) {
                if (m.containsKey(targetFieldName)) {
                    targetValues.put(targetFieldName, m.remove(targetFieldName));
                }
            }
        }
        return targetValues;
    }

    private void validateNumericInputFields(Map values, String className) throws AbstractDataFetcherException {
        for (NumericInputField numericField : InputFieldsInfo.getNumericInputFields(className)) {
            Field field = numericField.field();
            Object value = values.get(field.getName());
            if (value != null) {
                try {
                    validateNumericInputValue(value, numericField);
                } catch (ArithmeticException e) {
                    throw new TransformException(e, field, value);
                }
            }
        }
    }

    private void validateNumericInputValue(Object value, NumericInputField numericField)
            throws AbstractDataFetcherException {
        if (value instanceof Number number) {
            if (numericField.numberType() != null) {
                numericField.numberType().checkRange(number);
            }
        } else if (value instanceof Collection<?> collection) {
            for (Object element : collection) {
                if (element != null) {
                    validateNumericInputValue(element, numericField);
                }
            }
        } else if (value instanceof Map map && numericField.numberType() == null) {
            validateNumericInputFields(map, numericField.field().getReference().getClassName());
        } else if (value instanceof Optional<?> optional && optional.isPresent()) {
            validateNumericInputValue(optional.get(), numericField);
        }
    }

    private Object invokeTargetFields(Object target, String className, Map<String, Object> targetValues,
            DataFetchingEnvironment dfe) throws AbstractDataFetcherException {
        if (targetValues.isEmpty()) {
            return target;
        }
        Map<String, Operation> targetFields = InputFieldsInfo.getTargetFields(className);
        Object currentTarget = target;
        for (Map.Entry<String, Object> entry : targetValues.entrySet()) {
            Operation targetField = targetFields.get(entry.getKey());
            Object result = invokeTargetField(targetField, currentTarget, entry.getValue(), dfe);
            if (result != null && currentTarget.getClass().isAssignableFrom(result.getClass())) {
                currentTarget = result;
            }
        }
        return currentTarget;
    }

    private Object invokeTargetField(Operation targetField, Object target, Object targetValue, DataFetchingEnvironment dfe)
            throws AbstractDataFetcherException {
        Object[] transformedArguments = new Object[targetField.getParameterClassNames().size()];
        transformedArguments[targetField.getTargetParameterPosition()] = target;
        transformedArguments[targetField.getValueParameterPosition()] = getTargetValue(targetValue, targetField, dfe);
        try {
            ReflectionInvoker reflectionInvoker = new ReflectionInvoker(targetField.getClassName(),
                    targetField.getMethodName(),
                    targetField.getParameterClassNames());
            return reflectionInvoker.invoke(transformedArguments);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private Object getTargetValue(Object targetValue, Operation targetField, DataFetchingEnvironment dfe)
            throws AbstractDataFetcherException {
        if (targetValue == null) {
            if (targetField.hasWrapper() && targetField.getWrapper().isOptional()) {
                return Optional.empty();
            }
            return null;
        }
        if (targetField.hasWrapper() && targetField.getWrapper().isOptional()) {
            targetValue = Optional.of(targetValue);
        }
        return transformOrAdapt(targetValue, targetField, dfe);
    }

    /**
     * Recursively add null fields for creator parameters which are not present in this map.
     * This is required by Yasson to be able to deserialize an object from the map.
     */
    private Map includeNullCreatorParameters(Map m, Field field) {
        if (m == null) {
            return null;
        }
        String className = field.getReference().getClassName();
        Map result = new HashMap(m);
        for (final Field f : InputFieldsInfo.getCreatorParameters(className)) {
            String s = f.getName();
            if (result.containsKey(s)) {
                Object fieldValue = result.get(s);
                if (fieldValue instanceof Map) {
                    result.put(s, includeNullCreatorParameters((Map) result.get(s), f));
                } else if (fieldValue instanceof List) {
                    result.put(s, handleList((List) fieldValue, f));

                }
            } else {
                result.put(s, null);
            }
        }
        return result;
    }

    private List handleList(List list, Field field) {
        List result = new ArrayList();
        list.forEach(item -> {
            if (item instanceof Map) {
                result.add(includeNullCreatorParameters((Map) item, field));
            } else {
                result.add(item);
            }
        });
        return result;
    }

    /**
     * This is used once we have a valid jsonString, either from above or from complex default value from graphql-java
     *
     * @param jsonString the object represented as a json String
     * @param field the field as created while scanning
     * @return the correct object
     */
    private Object correctComplexObjectFromJsonString(String jsonString, Field field) throws AbstractDataFetcherException {
        Type type;
        String className;
        if (field.isAdaptingWith()) {
            className = field.getAdaptWith().getToReference().getClassName();
            type = getType(field.getAdaptWith().getToReference());
        } else {
            type = getType(field.getReference());
            className = field.getReference().getClassName();
        }

        try {
            ObjectMapper objectMapper = JacksonCreator.getObjectMapper(className);
            return objectMapper.readValue(jsonString, objectMapper.constructType(type));
        } catch (JacksonException jpe) {
            throw new TransformException(jpe, field, jsonString);
        }
    }

    /**
     * Build the (possible generic) type for this reference.
     *
     * @param reference the reference
     * @return the type
     */
    private Type getType(Reference reference) {
        Class<?> ownerClass = classloadingService.loadClass(reference.getClassName());
        if (!reference.hasParametrizedTypes()) {
            return ownerClass;
        }

        List<Type> typeParameters = new ArrayList<>();
        for (final TypeVariable<?> typeParameter : ownerClass.getTypeParameters()) {
            final Reference typeRef = reference.findByIdentifier(typeParameter.getName());
            typeParameters.add(getType(typeRef));
        }
        final Type[] types = typeParameters.toArray(new Type[0]);

        return new ParameterizedTypeImpl(ownerClass, types);
    }

    private static class ParameterizedTypeImpl implements ParameterizedType {
        private final Type ownerClass;
        private final Type[] types;

        public ParameterizedTypeImpl(final Type ownerClass, final Type[] types) {
            this.ownerClass = ownerClass;
            this.types = types;
        }

        @Override
        public Type getRawType() {
            return ownerClass;
        }

        @Override
        public Type getOwnerType() {
            return null;
        }

        @Override
        public Type[] getActualTypeArguments() {
            return types;
        }
    }

    /**
     * Apply map field values that were deferred during the JSON round-trip (see
     * {@link #correctComplexObjectFromMap(Map, Field, DataFetchingEnvironment)}).
     *
     * Records can not have their (final) fields patched via reflection, so for a record we build
     * a new instance via its canonical constructor instead, reusing the values Jackson already
     * bound for every other component.
     */
    private Object applyDeferredMapFields(Object result, Map<String, Object> deferredMapFields) {
        Class<?> resultClass = result.getClass();
        if (resultClass.isRecord()) {
            return applyDeferredMapFieldsToRecord(resultClass, result, deferredMapFields);
        }
        for (Map.Entry<String, Object> deferred : deferredMapFields.entrySet()) {
            try {
                java.lang.reflect.Field javaField = findField(resultClass, deferred.getKey());
                javaField.setAccessible(true);
                javaField.set(result, deferred.getValue());
            } catch (NoSuchFieldException | IllegalAccessException e) {
                throw new RuntimeException("Failed to set deferred map field: " + deferred.getKey(), e);
            }
        }
        return result;
    }

    private Object applyDeferredMapFieldsToRecord(Class<?> resultClass, Object result,
            Map<String, Object> deferredMapFields) {
        RecordComponent[] components = resultClass.getRecordComponents();
        Class<?>[] parameterTypes = new Class<?>[components.length];
        Object[] arguments = new Object[components.length];
        for (int i = 0; i < components.length; i++) {
            RecordComponent component = components[i];
            parameterTypes[i] = component.getType();
            if (deferredMapFields.containsKey(component.getName())) {
                arguments[i] = deferredMapFields.get(component.getName());
            } else {
                try {
                    arguments[i] = component.getAccessor().invoke(result);
                } catch (IllegalAccessException | InvocationTargetException e) {
                    throw new RuntimeException("Failed to read record component: " + component.getName(), e);
                }
            }
        }
        try {
            Constructor<?> canonicalConstructor = resultClass.getDeclaredConstructor(parameterTypes);
            canonicalConstructor.setAccessible(true);
            return canonicalConstructor.newInstance(arguments);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Failed to construct " + resultClass.getName() + " with deferred map fields", e);
        }
    }

    /**
     * Find a declared field in the class hierarchy.
     */
    private static java.lang.reflect.Field findField(Class<?> clazz, String fieldName) throws NoSuchFieldException {
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            try {
                return current.getDeclaredField(fieldName);
            } catch (NoSuchFieldException e) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(fieldName);
    }

    private static final String CONSTRUCTOR_METHOD_NAME = "<init>";
}
