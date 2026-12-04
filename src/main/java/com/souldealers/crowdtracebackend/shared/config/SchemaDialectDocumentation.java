package com.souldealers.crowdtracebackend.shared.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.JsonSchema;
import io.swagger.v3.oas.models.media.Schema;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Makes the published OpenAPI 3.1 schemas say what the API really sends:
 * <ul>
 * <li>A schema marked {@code nullable(true)} (the OpenAPI 3.0 keyword, which 3.1 output drops) lists "null" among
 * its types, or becomes {@code anyOf [$ref, null]} for a reference. Swagger drops
 * {@code @Schema(nullable = true)} beside a reference, so nullable reference properties are listed in
 * {@link #NULLABLE_REFERENCES}.</li>
 * <li>Timestamps are {@code LocalDateTime} written in UTC without an offset, which is not an RFC 3339
 * {@code date-time}; they are documented as {@code local-date-time} with a pattern. An Instant is marked
 * {@link #WITH_OFFSET} and stays a {@code date-time}.</li>
 * <li>Jackson writes every property, null or not, so every property of a success body is required. This is what
 * lets the breaking-change check report a removed field.</li>
 * </ul>
 */
@Component
class SchemaDialectDocumentation implements OpenApiCustomizer {

    static final String UTC = "UTC time without an offset, for example 2026-12-04T09:30:00; read it as UTC (for example, append Z before parsing).";
    /** Generated schema name to its reference properties the code leaves null (the author deleted the comment). */
    private static final Map<String, List<String>> NULLABLE_REFERENCES = Map.of(
            "CommentModerationQueueItem", List.of("author"),
            "CommentModerationView", List.of("author"));

    /** Marks a timestamp that is an Instant, written with an offset; it stays an RFC 3339 date-time. */
    static final String WITH_OFFSET = "x-with-offset";

    static final String PATTERN = "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}(:\\d{2}(\\.\\d{1,9})?)?$";

    @Override
    public void customise(OpenAPI openApi) {
        Set<Schema<?>> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        NULLABLE_REFERENCES.forEach((name, properties) -> properties.forEach(property -> {
            Schema<?> schema = openApi.getComponents().getSchemas().get(name);
            if (schema == null || schema.getProperties() == null || schema.getProperties().get(property) == null) {
                throw new IllegalStateException("No property " + name + "." + property + " to mark nullable");
            }
            schema.getProperties().get(property).setNullable(true);
        }));
        if (openApi.getComponents() != null && openApi.getComponents().getSchemas() != null) {
            fixAll(openApi.getComponents().getSchemas(), seen);
        }
        if (openApi.getPaths() == null) {
            return;
        }
        Set<Schema<?>> required = Collections.newSetFromMap(new IdentityHashMap<>());
        openApi.getPaths().forEach((path, item) -> item.readOperations().forEach(operation -> {
            if (path.startsWith("/api/") && operation.getResponses() != null) {
                operation.getResponses().forEach((status, response) -> {
                    if (status.startsWith("2") && response.getContent() != null) {
                        response.getContent().values().forEach(media -> requireAll(media.getSchema(),
                                openApi.getComponents().getSchemas(), required));
                    }
                });
            }
        }));
        openApi.getPaths().values().forEach(item -> item.readOperations().forEach(operation -> {
            if (operation.getParameters() != null) {
                operation.getParameters().forEach(p -> p.setSchema(fix(p.getSchema(), seen)));
            }
            if (operation.getRequestBody() != null) {
                fixContent(operation.getRequestBody().getContent(), seen);
            }
            if (operation.getResponses() != null) {
                operation.getResponses().values().forEach(response -> {
                    fixContent(response.getContent(), seen);
                    if (response.getHeaders() != null) {
                        response.getHeaders().values().forEach(h -> h.setSchema(fix(h.getSchema(), seen)));
                    }
                });
            }
        }));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void requireAll(Schema schema, Map<String, Schema> components, Set<Schema<?>> seen) {
        if (schema != null && schema.get$ref() != null) {
            schema = components.get(schema.get$ref().substring(schema.get$ref().lastIndexOf('/') + 1));
        }
        if (schema == null || !seen.add(schema)) {
            return;
        }
        if (schema.getProperties() != null) {
            Set<String> names = new LinkedHashSet<>(schema.getRequired() == null ? List.of() : schema.getRequired());
            names.addAll(schema.getProperties().keySet());
            schema.setRequired(new ArrayList<>(names));
            for (Object property : schema.getProperties().values()) {
                requireAll((Schema) property, components, seen);
            }
        }
        requireAll(schema.getItems(), components, seen);
        if (schema.getAdditionalProperties() instanceof Schema values) {
            requireAll(values, components, seen);
        }
        for (List<Schema> group : new List[] {schema.getAllOf(), schema.getAnyOf(), schema.getOneOf()}) {
            if (group != null) {
                group.forEach(member -> requireAll(member, components, seen));
            }
        }
    }

    private void fixContent(Content content, Set<Schema<?>> seen) {
        if (content != null) {
            content.values().forEach(media -> media.setSchema(fix(media.getSchema(), seen)));
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void fixAll(Map<String, Schema> schemas, Set<Schema<?>> seen) {
        schemas.replaceAll((name, schema) -> fix(schema, seen));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private Schema fix(Schema schema, Set<Schema<?>> seen) {
        if (schema == null || !seen.add(schema)) {
            return schema;
        }
        boolean withOffset = schema.getExtensions() != null && schema.getExtensions().remove(WITH_OFFSET) != null;
        if (withOffset && schema.getExtensions().isEmpty()) {
            schema.setExtensions(null);
        }
        if ("date-time".equals(schema.getFormat()) && !withOffset) {
            schema.setFormat("local-date-time");
            schema.setPattern(PATTERN);
            schema.setDescription(schema.getDescription() == null ? UTC : schema.getDescription() + ". " + UTC);
        }
        if (schema.getProperties() != null) {
            fixAll(schema.getProperties(), seen);
        }
        schema.setItems(fix(schema.getItems(), seen));
        if (schema.getAdditionalProperties() instanceof Schema additional) {
            schema.setAdditionalProperties(fix(additional, seen));
        }
        for (List<Schema> group : new List[] {schema.getAllOf(), schema.getAnyOf(), schema.getOneOf()}) {
            if (group != null) {
                group.replaceAll(member -> fix(member, seen));
            }
        }
        if (!Boolean.TRUE.equals(schema.getNullable())) {
            return schema;
        }
        schema.setNullable(null);
        if (schema.get$ref() != null) {
            Schema reference = new Schema<>().$ref(schema.get$ref());
            schema.set$ref(null);
            return new JsonSchema().description(schema.getDescription()).anyOf(List.of(reference,
                    new JsonSchema().types(new LinkedHashSet<>(List.of("null")))));
        }
        Set<String> types = new LinkedHashSet<>();
        if (schema.getTypes() != null) {
            types.addAll(schema.getTypes());
        } else if (schema.getType() != null) {
            types.add(schema.getType());
        }
        types.add("null");
        schema.setTypes(types);
        if (schema.getEnum() != null) {
            List<Object> values = new ArrayList<>(schema.getEnum());
            values.add(null);
            schema.setEnum(values);
        }
        return schema;
    }
}
