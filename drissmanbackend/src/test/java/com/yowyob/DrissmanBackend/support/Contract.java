package com.yowyob.DrissmanBackend.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.JsonNode;

/** Compare les réponses réelles au contrat docs/api/drissman-openapi.yaml. */
public final class Contract {

    private static final Map<String, Object> DOC = load();

    private Contract() {
    }

    private static Map<String, Object> load() {
        try (Reader reader = Files.newBufferedReader(Path.of("docs/api/drissman-openapi.yaml"))) {
            return new Yaml().load(reader);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return (Map<String, Object>) value;
    }

    public static Map<String, Object> paths() {
        return map(DOC.get("paths"));
    }

    private static Map<String, Object> resolve(Map<String, Object> node) {
        Object ref = node.get("$ref");
        if (ref == null) return node;
        Object target = DOC;
        for (String part : ref.toString().substring(2).split("/")) target = map(target).get(part);
        return map(target);
    }

    /** Statut documenté, champs obligatoires présents, aucun champ inconnu, types et énumérations respectés. */
    public static void check(String method, String path, int status, JsonNode body) {
        String route = paths().keySet().stream()
                .filter(p -> path.split("\\?")[0].matches(p.replaceAll("\\{[^}]+}", "[^/]+")))
                .min((a, b) -> Long.compare(variables(a), variables(b)))
                .orElseThrow(() -> new AssertionError("Chemin absent du contrat : " + path));
        Map<String, Object> operation = map(map(paths().get(route)).get(method.toLowerCase()));
        assertThat(operation).as(method + " " + route).isNotNull().containsEntry("x-implemented", true);
        Map<String, Object> responses = map(operation.get("responses"));
        assertThat(responses.keySet()).as(method + " " + route).contains(String.valueOf(status));
        Map<String, Object> content = map(resolve(map(responses.get(String.valueOf(status)))).get("content"));
        if (content == null) {
            assertThat(body).isNull();
            return;
        }
        Map<String, Object> schema = map(map(content.values().iterator().next()).get("schema"));
        if (body != null) validate(route, schema, body);
    }

    private static long variables(String route) {
        return route.chars().filter(c -> c == '{').count();
    }

    private static void validate(String where, Map<String, Object> raw, JsonNode value) {
        Map<String, Object> schema = resolve(raw);
        if (schema.get("enum") instanceof List<?> values) {
            assertThat(values.stream().map(String::valueOf).toList()).as(where).contains(value.asString());
            return;
        }
        switch (String.valueOf(schema.get("type"))) {
            case "array" -> {
                assertThat(value.isArray()).as(where).isTrue();
                value.forEach(item -> validate(where + "[]", map(schema.get("items")), item));
            }
            case "object" -> {
                assertThat(value.isObject()).as(where).isTrue();
                Map<String, Object> properties = map(schema.get("properties"));
                if (schema.get("required") instanceof List<?> required) {
                    required.forEach(name -> assertThat(value.has((String) name)).as(where + "." + name).isTrue());
                }
                value.properties().forEach(e -> {
                    assertThat(properties).as(where).containsKey(e.getKey());
                    validate(where + "." + e.getKey(), map(properties.get(e.getKey())), e.getValue());
                });
            }
            case "integer" -> assertThat(value.isIntegralNumber()).as(where).isTrue();
            case "boolean" -> assertThat(value.isBoolean()).as(where).isTrue();
            case "string" -> assertThat(value.isString()).as(where).isTrue();
            default -> { }
        }
    }
}
