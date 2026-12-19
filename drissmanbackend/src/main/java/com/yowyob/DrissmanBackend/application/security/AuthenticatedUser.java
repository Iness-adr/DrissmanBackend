package com.yowyob.DrissmanBackend.application.security;

import java.util.Set;
import java.util.UUID;

/**
 * Utilisateur issu du jeton Kernel vérifié. Rien ici ne vient d'un en-tête ou d'un paramètre du client.
 *
 * @param organizationId organisation du contexte ; nul pour un élève
 * @param siteId         agence Kernel du contexte ; nul si le rôle couvre toute l'organisation
 * @param owner          il a créé cette auto-école : il y a tous les droits, sur tous les sites
 * @param accessToken    relayé au Kernel pour agir au nom de l'utilisateur
 */
public record AuthenticatedUser(UUID userId, UUID organizationId, UUID siteId, Set<String> permissions,
        boolean owner, String accessToken) {

    private static final UUID SYSTEM_ID = new UUID(0, 0);

    /** Visiteur sans jeton : il ne voit que la vitrine. */
    public static final AuthenticatedUser VISITOR = new AuthenticatedUser(SYSTEM_ID, null, null, Set.of(), false, "");

    /** Traitement interne sans utilisateur connecté, limité à une auto-école (confirmation de paiement). */
    public static AuthenticatedUser system(UUID organizationId) {
        return new AuthenticatedUser(SYSTEM_ID, organizationId, null, Set.of(), false, "");
    }

    /** Même personne, rattachée à cette auto-école et sans aucun droit : à utiliser une fois l'accès vérifié. */
    public AuthenticatedUser within(UUID organization) {
        return new AuthenticatedUser(userId, organization, null, Set.of(), false, accessToken);
    }

    /** Être propriétaire donne tous les droits sur son auto-école, aucun sur la plateforme. */
    public boolean has(Permission permission) {
        return permissions.contains(permission.code()) || (owner && permission != Permission.PLATFORM_MANAGE);
    }

    /** Le jeton ne doit jamais finir dans un journal. */
    @Override
    public String toString() {
        return "AuthenticatedUser[" + userId + ", org=" + organizationId + ", site=" + siteId + "]";
    }
}
