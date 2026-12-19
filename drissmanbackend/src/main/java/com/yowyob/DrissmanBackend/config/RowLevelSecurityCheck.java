package com.yowyob.DrissmanBackend.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;

/** PostgreSQL ignore silencieusement les politiques RLS pour un superutilisateur : on le signale. */
@Component
public class RowLevelSecurityCheck {

    private static final Logger LOGGER = LoggerFactory.getLogger(RowLevelSecurityCheck.class);

    private final DatabaseClient db;

    public RowLevelSecurityCheck(DatabaseClient db) {
        this.db = db;
    }

    @EventListener(ApplicationReadyEvent.class)
    void verify() {
        db.sql("SELECT rolsuper OR rolbypassrls FROM pg_roles WHERE rolname = current_user").mapValue(Boolean.class)
                .one().subscribe(bypassed -> {
                    if (bypassed) {
                        LOGGER.error("Le rôle PostgreSQL de l'application contourne l'isolation entre auto-écoles "
                                + "(SUPERUSER ou BYPASSRLS). Utilisez un rôle ordinaire.");
                    }
                }, error -> LOGGER.warn("Contrôle de l'isolation PostgreSQL impossible", error));
    }
}
