package rw.misic.parkingmanager.integrations.service.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.integrations.models.common.AuthProviderKind;
import rw.misic.parkingmanager.integrations.models.database.parking_manager.AuthProvider;
import rw.misic.parkingmanager.integrations.repository.read.parking_manager.AuthProviderReadRepository;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Applies an {@link AuthProvider} to an outbound request. {@code BASIC} is fully implemented;
 * {@code USERNAME_PASSWORD} is a stub — the interface + enum entry are wired so the executor
 * won't crash on templates that reference it, but it logs a warn and skips injection until
 * implemented.
 */
@Component
public class AuthApplier {

    private static final Logger log = LoggerFactory.getLogger(AuthApplier.class);

    private final AuthProviderReadRepository repo;

    public AuthApplier(AuthProviderReadRepository repo) {
        this.repo = repo;
    }

    /**
     * Returns a (possibly empty) header map to merge into the outbound request. The template's
     * own headers win on key conflicts — auth is additive only.
     */
    public Map<String, String> apply(String providerName) {
        if (providerName == null || providerName.isBlank()) return Map.of();
        Optional<AuthProvider> maybe = repo.findByName(providerName);
        if (maybe.isEmpty()) {
            log.warn("auth provider '{}' not found — proceeding without auth", providerName);
            return Map.of();
        }
        AuthProvider p = maybe.get();
        if (!p.isEnabled()) {
            log.warn("auth provider '{}' disabled — proceeding without auth", providerName);
            return Map.of();
        }
        return switch (p.getKind()) {
            case BASIC             -> applyBasic(p);
            case USERNAME_PASSWORD -> applyUsernamePassword(p);
        };
    }

    private static Map<String, String> applyBasic(AuthProvider p) {
        if (p.getConfiguration() == null) return Map.of();
        String header = p.getConfiguration().has("header") && !p.getConfiguration().get("header").isNull()
                ? p.getConfiguration().get("header").asString()
                : null;
        if (header != null && !header.isBlank()) {
            return Map.of("Authorization", header.startsWith("Basic ") ? header : "Basic " + header);
        }
        String username = p.getConfiguration().has("username") ? p.getConfiguration().get("username").asString() : null;
        String password = p.getConfiguration().has("password") ? p.getConfiguration().get("password").asString() : null;
        if (username == null || password == null) return Map.of();
        String encoded = Base64.getEncoder().encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
        Map<String, String> out = new LinkedHashMap<>();
        out.put("Authorization", "Basic " + encoded);
        return out;
    }

    /**
     * Username/password flow — stub. Real impl should:
     * 1. POST to {@code tokenEndpoint} with the username/password
     * 2. Extract token at {@code tokenPath}; cache for {@code expiresInPath} seconds
     * 3. Re-exchange on 401 or expiry
     * 4. Return {@code "Authorization": tokenType + " " + token}.
     * <p>For now, logs and returns empty so a template referencing this kind still runs (unauthenticated).
     */
    private static Map<String, String> applyUsernamePassword(AuthProvider p) {
        log.warn("auth provider '{}' uses USERNAME_PASSWORD — not yet implemented, proceeding without auth", p.getName());
        return Map.of();
    }
}
