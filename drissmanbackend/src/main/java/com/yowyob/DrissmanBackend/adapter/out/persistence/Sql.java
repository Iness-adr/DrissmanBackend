package com.yowyob.DrissmanBackend.adapter.out.persistence;

import io.r2dbc.postgresql.api.PostgresqlException;
import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.springframework.r2dbc.core.DatabaseClient.GenericExecuteSpec;

/** Petits outils communs aux dépôts. */
final class Sql {

    private Sql() {
    }

    static GenericExecuteSpec bindNullable(GenericExecuteSpec spec, String name, Object value, Class<?> type) {
        return value == null ? spec.bindNull(name, type) : spec.bind(name, value);
    }

    static GenericExecuteSpec bindAll(GenericExecuteSpec spec, Map<String, Object> values) {
        GenericExecuteSpec bound = spec;
        for (Map.Entry<String, Object> e : values.entrySet()) bound = bound.bind(e.getKey(), e.getValue());
        return bound;
    }

    static String name(Enum<?> value) {
        return value == null ? null : value.name();
    }

    static String[] names(Collection<? extends Enum<?>> values) {
        return values.stream().map(Enum::name).sorted().toArray(String[]::new);
    }

    static <E extends Enum<E>> Set<E> enums(Class<E> type, String[] names) {
        return Arrays.stream(names).map(n -> Enum.valueOf(type, n)).collect(Collectors.toCollection(TreeSet::new));
    }

    /** Nom de la contrainte violée, si l'erreur vient d'une contrainte PostgreSQL. */
    static Optional<String> violatedConstraint(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof PostgresqlException pg) return pg.getErrorDetails().getConstraintName();
        }
        return Optional.empty();
    }
}
