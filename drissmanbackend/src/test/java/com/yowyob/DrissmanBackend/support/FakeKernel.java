package com.yowyob.DrissmanBackend.support;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import tools.jackson.databind.json.JsonMapper;

/**
 * Faux Kernel parlant HTTP, avec les chemins et les noms de champs publiés par l'OpenAPI du vrai Kernel.
 * Il refuse un appel sans jeton utilisateur ou dont l'organisation relayée n'est pas celle demandée.
 */
public final class FakeKernel {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    public final List<Map<String, Object>> employees = new CopyOnWriteArrayList<>();
    public final List<Map<String, Object>> agencies = new CopyOnWriteArrayList<>();
    public final List<Map<String, Object>> resources = new CopyOnWriteArrayList<>();
    public final List<Map<String, Object>> organizations = new CopyOnWriteArrayList<>();
    /** Ordres de paiement par identifiant ; le test change leur statut comme le ferait l'opérateur. */
    public final Map<String, Map<String, Object>> orders = new ConcurrentHashMap<>();
    /** Compte sans acteur économique : le Kernel exige d'en créer un avant une organisation. */
    private final Map<String, String> businessActors = new ConcurrentHashMap<>();
    public final List<Request> requests = new CopyOnWriteArrayList<>();
    /** Réponse forcée par chemin, pour simuler une panne. */
    public final Map<String, Integer> failures = new ConcurrentHashMap<>();
    private final Map<String, byte[]> files = new ConcurrentHashMap<>();
    private final RSAKey key;
    private final HttpServer server;

    public FakeKernel() {
        try {
            key = new RSAKeyGenerator(2048).keyID("test-key").generate();
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (JOSEException | IOException e) {
            throw new IllegalStateException(e);
        }
        server.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "fake-kernel");
            t.setDaemon(true);
            return t;
        }));
        server.createContext("/", this::handle);
        server.start();
    }

    public record Request(String method, URI uri, Map<String, List<String>> headers, String body) {
    }

    public String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public String token(UUID userId, UUID organizationId, UUID siteId, List<String> permissions) {
        return token(key, "kernel-core", Instant.now().plusSeconds(600), userId, organizationId, siteId, permissions);
    }

    public static String token(RSAKey signer, String issuer, Instant expiresAt, UUID userId, UUID organizationId,
            UUID siteId, List<String> permissions) {
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder().subject(userId.toString()).issuer(issuer)
                .issueTime(Date.from(expiresAt.minusSeconds(900))).expirationTime(Date.from(expiresAt))
                .claim("permissions", permissions);
        if (organizationId != null) claims.claim("organizationId", organizationId.toString());
        if (siteId != null) claims.claim("agencyId", siteId.toString());
        try {
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key").build(),
                    claims.build());
            jwt.sign(new RSASSASigner(signer));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    public RSAKey key() {
        return key;
    }

    private void handle(HttpExchange http) throws IOException {
        String path = http.getRequestURI().getPath();
        byte[] body = http.getRequestBody().readAllBytes();
        requests.add(new Request(http.getRequestMethod(), http.getRequestURI(), Map.copyOf(http.getRequestHeaders()),
                new String(body, StandardCharsets.ISO_8859_1)));
        try {
            if (path.equals("/.well-known/jwks.json")) {
                send(http, 200, new JWKSet(key.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8));
                return;
            }
            Integer failure = failures.get(path);
            if (failure != null) {
                send(http, failure, "{\"success\":false}".getBytes(StandardCharsets.UTF_8));
                return;
            }
            if (path.startsWith("/api/payments/orders")) {
                payments(http, path, body);
                return;
            }
            String authorization = http.getRequestHeaders().getFirst("Authorization");
            if (authorization == null || !authorization.startsWith("Bearer ")) {
                send(http, 401, new byte[0]);
                return;
            }
            route(http, path, body, SignedJWT.parse(authorization.substring(7)).getJWTClaimsSet().getSubject());
        } catch (Exception e) {
            send(http, 500, String.valueOf(e).getBytes(StandardCharsets.UTF_8));
        }
    }

    /** Appels faits au nom de l'application : identifiants machine, sans utilisateur. Idempotents par clé. */
    private void payments(HttpExchange http, String path, byte[] body) throws IOException {
        if (http.getRequestHeaders().getFirst("X-Client-Id") == null) {
            send(http, 401, new byte[0]);
            return;
        }
        if (path.equals("/api/payments/orders")) {
            Map<String, Object> asked = JSON.readValue(body, Map.class);
            String key = (String) asked.get("idempotencyKey");
            Map<String, Object> order = orders.values().stream().filter(o -> key.equals(o.get("idempotencyKey")))
                    .findFirst().orElseGet(() -> {
                        Map<String, Object> created = new ConcurrentHashMap<>(asked);
                        created.put("id", "ord-" + UUID.randomUUID());
                        created.put("status", "PENDING");
                        created.put("providerReference", "ref-" + key.substring(0, 8));
                        orders.put((String) created.get("id"), created);
                        return created;
                    });
            ok(http, order);
        } else {
            Map<String, Object> order = orders.get(path.split("/")[4]);
            if (order == null) send(http, 404, new byte[0]);
            else ok(http, order);
        }
    }

    private static Map<String, Object> created(byte[] body, Object... extra) {
        Map<String, Object> created = new LinkedHashMap<>(JSON.readValue(body, Map.class));
        created.put("id", UUID.randomUUID().toString());
        for (int i = 0; i < extra.length; i += 2) created.put((String) extra[i], extra[i + 1]);
        return created;
    }

    private void route(HttpExchange http, String path, byte[] body, String userId) throws IOException {
        String method = http.getRequestMethod();
        String org = http.getRequestHeaders().getFirst("X-Organization-Id");
        String query = String.valueOf(http.getRequestURI().getQuery());
        if (path.equals("/api/employees")) {
            if (!query.contains("organizationId=" + org)) send(http, 403, new byte[0]);
            else ok(http, employees.stream().filter(e -> org.equals(e.get("organizationId"))).toList());
        } else if (path.equals("/api/employees/invite")) {
            if (!query.contains("organizationId=" + org)) {
                send(http, 403, new byte[0]);
                return;
            }
            Map<String, Object> member = created(body, "organizationId", org, "status", "INVITED");
            employees.add(member);
            ok(http, member);
        } else if (path.startsWith("/api/employees/") && method.equals("DELETE")) {
            employees.removeIf(e -> path.endsWith((String) e.get("id")));
            send(http, 200, "{\"success\":true}".getBytes(StandardCharsets.UTF_8));
        } else if (path.equals("/api/actors/onboarding")) {
            Map<String, Object> actor = created(body);
            businessActors.put(userId, (String) actor.get("id"));
            ok(http, actor);
        } else if (path.equals("/api/organizations/my")) {
            ok(http, organizations.stream().filter(o -> String.valueOf(businessActors.get(userId))
                    .equals(o.get("businessActorId"))).toList());
        } else if (path.equals("/api/organizations") && method.equals("POST")) {
            Map<String, Object> organization = created(body);
            if (!String.valueOf(businessActors.get(userId)).equals(organization.get("businessActorId"))) {
                send(http, 403, new byte[0]);
                return;
            }
            organizations.add(organization);
            ok(http, organization);
        } else if (path.startsWith("/api/organizations/")) {
            String[] parts = path.split("/");
            if (!parts[3].equals(org)) {
                send(http, 403, new byte[0]);
            } else if (parts[4].equals("agencies") && method.equals("POST")) {
                Map<String, Object> agency = created(body, "organizationId", org);
                agencies.add(agency);
                ok(http, agency);
            } else if (parts[4].equals("agencies") && method.equals("PATCH")) {
                ok(http, created(body, "id", parts[5]));
            } else if (method.equals("POST") && !parts[4].equals("resources")) {
                // Services souscrits et décisions de gouvernance.
                ok(http, Map.of("id", org));
            } else if (parts[4].equals("agencies")) {
                ok(http, agencies.stream().filter(a -> org.equals(a.get("organizationId"))).toList());
            } else if (method.equals("GET")) {
                ok(http, resources.stream().filter(r -> org.equals(r.get("organizationId"))).toList());
            } else {
                Map<String, Object> created = new LinkedHashMap<>(JSON.readValue(body, Map.class));
                created.put("id", UUID.randomUUID().toString());
                created.put("organizationId", org);
                created.put("status", "AVAILABLE");
                resources.add(created);
                ok(http, created);
            }
        } else if (path.equals("/api/users/me")) {
            Map<String, Object> me = new LinkedHashMap<>(Map.of("id", userId, "firstName", "Prénom", "lastName", "Nom",
                    "email", "test@example.org", "phoneNumber", "+237600000000", "status", "ACTIVE"));
            me.put("businessActorId", businessActors.get(userId));
            ok(http, me);
        } else if (path.equals("/api/auth/me/memberships")) {
            ok(http, List.of(Map.of("tenantId", UUID.randomUUID().toString(), "organizationId",
                    UUID.randomUUID().toString(), "organizationName", "Auto-école Test", "roleCode", "GERANT",
                    "roleName", "Gérant", "scopeType", "AGENCY", "permissions", List.of("drissman:lesson:plan"))));
        } else if (path.equals("/api/actors/me/identity") && method.equals("PUT")) {
            Map<String, Object> actor = new LinkedHashMap<>(Map.of("id", UUID.randomUUID().toString(), "firstName",
                    "Prénom", "lastName", "Nom", "email", "test@example.org", "phoneNumber", "+237600000000"));
            actor.putAll(JSON.readValue(body, Map.class));
            ok(http, actor);
        } else if (path.equals("/api/files") && method.equals("POST")) {
            String id = UUID.randomUUID().toString();
            files.put(id, filePart(body));
            ok(http, Map.of("id", id, "fileName", "x", "visibility", "PRIVATE"));
        } else if (path.matches("/api/files/[^/]+/content")) {
            byte[] content = files.get(path.split("/")[3]);
            http.getResponseHeaders().set("Content-Disposition", "inline; filename=\"piece.pdf\"");
            http.getResponseHeaders().set("Content-Type", "application/pdf");
            http.sendResponseHeaders(200, content.length);
            http.getResponseBody().write(content);
            http.close();
        } else {
            send(http, 404, new byte[0]);
        }
    }

    /** Contenu de la partie « file » : entre la première ligne vide et la limite finale. */
    private static byte[] filePart(byte[] multipart) {
        String text = new String(multipart, StandardCharsets.ISO_8859_1);
        String boundary = text.substring(0, text.indexOf("\r\n"));
        if (!text.contains("name=\"file\"")) throw new IllegalArgumentException("partie file absente");
        int start = text.indexOf("\r\n\r\n") + 4;
        return text.substring(start, text.indexOf("\r\n" + boundary, start)).getBytes(StandardCharsets.ISO_8859_1);
    }

    private static void ok(HttpExchange http, Object data) throws IOException {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("success", true);
        envelope.put("data", data);
        envelope.put("message", "OK");
        envelope.put("errorCode", null);
        envelope.put("timestamp", Instant.now().toString());
        send(http, 200, JSON.writeValueAsBytes(envelope));
    }

    private static void send(HttpExchange http, int status, byte[] body) throws IOException {
        http.getResponseHeaders().set("Content-Type", "application/json");
        http.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        if (body.length > 0) http.getResponseBody().write(body);
        http.close();
    }

    public List<Request> calls(String method, String path) {
        return new ArrayList<>(requests).stream()
                .filter(r -> r.method().equals(method) && r.uri().getPath().equals(path)).toList();
    }
}
