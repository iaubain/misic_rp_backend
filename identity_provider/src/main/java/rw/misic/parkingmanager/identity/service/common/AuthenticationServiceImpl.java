package rw.misic.parkingmanager.identity.service.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import rw.misic.parkingmanager.identity.config.AuthProperties;
import rw.misic.parkingmanager.identity.models.common.AuthenticateRequest;
import rw.misic.parkingmanager.identity.models.common.AuthenticateResponse;
import rw.misic.parkingmanager.identity.models.common.DeploymentBlock;
import rw.misic.parkingmanager.identity.models.common.DeploymentSnapshot;
import rw.misic.parkingmanager.identity.models.common.ProfileBlock;
import rw.misic.parkingmanager.identity.models.common.ProfileSnapshot;
import rw.misic.parkingmanager.identity.models.common.RefreshRequest;
import rw.misic.parkingmanager.identity.models.common.RefreshResponse;
import rw.misic.parkingmanager.identity.models.common.RoleBlock;
import rw.misic.parkingmanager.identity.models.common.RoleSnapshot;
import rw.misic.parkingmanager.identity.models.common.SessionBlock;
import rw.misic.parkingmanager.identity.models.common.StatusBlock;
import rw.misic.parkingmanager.identity.models.common.SupervisorBlock;
import rw.misic.parkingmanager.identity.models.common.ValidateResponse;
import rw.misic.parkingmanager.identity.models.database.parking_manager.UserSession;
import rw.misic.parkingmanager.identity.repository.write.parking_manager.UserSessionWriteRepository;
import rw.misic.parkingmanager.identity.service.auth.TokenValidator;
import rw.misic.parkingmanager.identity.service.event.SessionLogoutEvent;
import rw.misic.parkingmanager.integrations.misiclegacy.MisicLegacyAuthFacade;
import rw.misic.parkingmanager.integrations.misiclegacy.model.MisicLegacyAuthResponse;
import rw.misic.parkingmanager.integrations.misiclegacy.model.MisicLegacyFieldAgentResponse;
import rw.misic.parkingmanager.integrations.misiclegacy.model.MisicLegacyStatus;
import rw.misic.parkingmanager.utilities.UtilIdGenerator;
import rw.misic.parkingmanager.utilities.UtilJwt;
import rw.misic.parkingmanager.utilities.UtilSerializer;
import rw.misic.parkingmanager.utilities.exception.ApplicationException;
import rw.misic.parkingmanager.utilities.query.FilterCriterion;
import rw.misic.parkingmanager.utilities.query.FilterOperator;
import rw.misic.parkingmanager.utilities.query.FilterRequest;
import rw.misic.parkingmanager.utilities.query.PageResponse;
import rw.misic.parkingmanager.utilities.service.RequestBaseData;
import tools.jackson.databind.JsonNode;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AuthenticationServiceImpl implements AuthenticationService {

    private static final Logger log = LoggerFactory.getLogger(AuthenticationServiceImpl.class);

    private final MisicLegacyAuthFacade legacy;
    private final UserSessionService sessionService;
    private final UserSessionWriteRepository sessionWriteRepo;
    private final AuthProperties props;
    private final ApplicationEventPublisher events;
    private final Map<String, TokenValidator> validatorByType;
    /** Nullable — marketplace module may be absent (unit tests, slimmed deploys). */
    private final rw.misic.parkingmanager.marketplace_util.AppUpdateResolver appUpdateResolver;

    public AuthenticationServiceImpl(
            MisicLegacyAuthFacade legacy,
            UserSessionService sessionService,
            UserSessionWriteRepository sessionWriteRepo,
            AuthProperties props,
            ApplicationEventPublisher events,
            List<TokenValidator> tokenValidators,
            org.springframework.beans.factory.ObjectProvider<rw.misic.parkingmanager.marketplace_util.AppUpdateResolver> appUpdateResolver
    ) {
        this.legacy = legacy;
        this.sessionService = sessionService;
        this.sessionWriteRepo = sessionWriteRepo;
        this.props = props;
        this.events = events;
        this.validatorByType = tokenValidators.stream()
                .collect(Collectors.toMap(
                        v -> v.supportedType().toLowerCase(Locale.ROOT),
                        v -> v));
        this.appUpdateResolver = appUpdateResolver.getIfAvailable();
        log.info("registered token validators: {}; appUpdateResolver={}",
                validatorByType.keySet(), this.appUpdateResolver == null ? "absent" : "present");
    }

    @Override
    @Transactional(transactionManager = "parkingManagerWriteTransactionManager")
    public AuthenticateResponse authenticate(RequestBaseData ctx, AuthenticateRequest request) {
        MisicLegacyAuthResponse auth = legacy.authenticate(request.phoneNumber(), request.pin());
        if (auth == null || auth.status() == null) {
            log.warn("upstream auth returned empty body for {}", request.phoneNumber());
            return AuthenticateResponse.failure(new StatusBlock(102, "empty auth response"));
        }
        if (!auth.status().isOk()) {
            log.info("upstream auth non-ok for {}: {}", request.phoneNumber(), auth.status());
            return AuthenticateResponse.failure(toStatusBlock(auth.status()));
        }

        MisicLegacyFieldAgentResponse agent = legacy.lookupFieldAgent(request.phoneNumber());
        if (agent == null || agent.userId() == null) {
            return AuthenticateResponse.failure(new StatusBlock(102, "profile not found"));
        }

        List<Integer> allowed = props.getAllowedRoleIds();
        if (allowed == null || !allowed.contains(agent.roleId())) {
            return AuthenticateResponse.failure(new StatusBlock(103, "role " + agent.roleId() + " not allowed"));
        }

        // Build typed snapshots then serialize to JsonNode for storage
        ProfileSnapshot profileSnapshot = new ProfileSnapshot(
                String.valueOf(agent.userId()), agent.phoneNumber(),
                trim(agent.fName() + " " + nullSafe(agent.otherNames()))
        );
        RoleSnapshot roleSnapshot = new RoleSnapshot(
                String.valueOf(agent.roleId()), agent.roleName()
        );
        DeploymentSnapshot deploymentSnapshot = new DeploymentSnapshot(
                new DeploymentSnapshot.ZoneRef(agent.agentZoneId(), agent.agentZoneName()),
                new DeploymentSnapshot.LocationRef(agent.locationId(), agent.locationName()),
                new DeploymentSnapshot.SupervisorRef(agent.supervisorId(), agent.supervisorMsisdn(), agent.supervisorNames())
        );

        // Pre-assign sessionId so it can be baked into the JWT's sid claim. A fresh per-session
        // salt means re-issuing today's tokens (different salt) cannot be used to forge against
        // yesterday's secret even if the server key hasn't rotated.
        String sessionId = UtilIdGenerator.generateUUID();
        String sessionSalt = UtilJwt.newSessionSalt();
        String sessionSecret = UtilJwt.deriveSessionSecret(
                props.getJwtServerKey(), request.device().id(), sessionId, sessionSalt);

        int ttlSec = props.getAccessTokenTtlMinutes() * 60;

        String names = trim(agent.fName() + " " + nullSafe(agent.otherNames()));
        Map<String, Object> extraClaims = buildAuthClaims(agent, names);

        // sub claim is the HMAC-pseudonymised user id — stable per user, opaque to peers.
        // Server-side authz uses sid (session id) for lookup, not sub, so the raw userId
        // never has to leave the backend.
        String subject = UtilJwt.digestUserId(props.getJwtServerKey(), String.valueOf(agent.userId()));
        String accessToken = UtilJwt.generate(
                sessionId, subject, sessionSecret, ttlSec, extraClaims);
        String refreshToken = UUID.randomUUID().toString();

        UserSession session = new UserSession();
        session.setId(sessionId);
        session.setUserId(String.valueOf(agent.userId()));
        session.setUsername(agent.phoneNumber());
        session.setSessionSecret(sessionSecret);
        session.setSessionSalt(sessionSalt);
        session.setProfile(UtilSerializer.toJsonNode(profileSnapshot));
        session.setRole(UtilSerializer.toJsonNode(roleSnapshot));
        session.setDeployment(UtilSerializer.toJsonNode(deploymentSnapshot));
        session.setDevice(UtilSerializer.toJsonNode(request.device()));
        // firebaseToken is @JsonProperty(WRITE_ONLY) on DeviceInfo, so it's stripped from the
        // device JsonNode above. Capture it explicitly onto the dedicated column.
        if (request.device().firebaseToken() != null && !request.device().firebaseToken().isBlank()) {
            session.setFirebaseToken(request.device().firebaseToken());
        }
        session.setSessionTokens(buildTokensNode(props.getTokenType(), accessToken, refreshToken, ttlSec));
        session.setSessionStarts(new Date());
        session.setActive(true);
        session.setCreatedBy(currentUser(ctx));

        UserSession saved = sessionWriteRepo.save(session);
        events.publishEvent(new rw.misic.parkingmanager.identity.service.event.SuccessfulAuthenticationEvent(
                saved.getUserId(), saved.getId(), saved.getSessionStarts()));
        log.info("session {} created for userId={} ({})", saved.getId(), agent.userId(), agent.phoneNumber());

        // Ask the marketplace resolver for the latest-release view from the device's perspective.
        // Null-safe on both the resolver (may not be in the classpath) and on inputs (mobile may
        // not yet send app identity fields — in which case the mobile uses /application/checkUpdate).
        rw.misic.parkingmanager.marketplace_util.AppUpdateInfo appUpdate = null;
        if (appUpdateResolver != null) {
            try {
                appUpdate = appUpdateResolver.resolve(
                        request.device().appName(),
                        request.device().packageName(),
                        request.device().countryCode(),
                        request.device().versionCode(),
                        request.device().id());
            } catch (Exception ex) {
                // Never let a marketplace blip block authentication.
                log.warn("appUpdate resolution for session {} failed: {}", saved.getId(), ex.getMessage());
            }
        }

        return AuthenticateResponse.success(
                new SessionBlock(saved.getId(), props.getTokenType(), accessToken, refreshToken, ttlSec),
                new ProfileBlock(agent.phoneNumber(), names),
                new RoleBlock(agent.roleId(), agent.roleName()),
                new DeploymentBlock(
                        new DeploymentBlock.ZoneRef(agent.agentZoneId(), agent.agentZoneName()),
                        new DeploymentBlock.LocationRef(agent.locationId(), agent.locationName())
                ),
                new SupervisorBlock(agent.supervisorId(), agent.supervisorMsisdn(), agent.supervisorNames()),
                appUpdate
        );
    }

    @Override
    public RefreshResponse refresh(RequestBaseData ctx, RefreshRequest request) {
        UserSession session = requireActiveByRefreshToken(ctx, request.refreshToken());

        if (session.getSessionSecret() == null || session.getSessionSecret().isBlank()) {
            throw ApplicationException.unauthorized("SESSION_SECRET_MISSING",
                    "session was created before JWT support — re-authenticate");
        }

        int ttlSec = props.getAccessTokenTtlMinutes() * 60;
        Map<String, Object> extraClaims = buildAuthClaimsFromSession(session);
        // sub is the HMAC-pseudonymised user id — same derivation as /authenticate so refreshed
        // tokens don't leak the raw session.userId. (Prior refresh path passed the raw id here
        // and bypassed digestUserId — fixed.)
        String subject = UtilJwt.digestUserId(props.getJwtServerKey(), session.getUserId());
        String newAccess = UtilJwt.generate(session.getId(), subject,
                session.getSessionSecret(), ttlSec, extraClaims);
        // Keep the refresh token stable across refreshes — the mobile stores it once at login
        // and reuses it until the session is logged out or archived by the scheduler. Only the
        // access token (and its claims) rotates here.
        String refreshToken = request.refreshToken();

        sessionService.patch(ctx, session.getId(), Map.of(
                "sessionTokens", Map.of(
                        "type", props.getTokenType(),
                        "accessToken", newAccess,
                        "refreshToken", refreshToken,
                        "expiresInSec", ttlSec
                )
        ));

        return new RefreshResponse(props.getTokenType(), newAccess, refreshToken, ttlSec);
    }

    @Override
    public void logout(RequestBaseData ctx, RefreshRequest request) {
        UserSession session = requireActiveByRefreshToken(ctx, request.refreshToken());
        events.publishEvent(new SessionLogoutEvent(session.getId()));
    }

    @Override
    public ValidateResponse validate(RequestBaseData ctx, String authorizationHeader, String type, String deviceId) {
        if (type == null || type.isBlank()) {
            throw ApplicationException.badRequest("TOKEN_TYPE_REQUIRED", "type query parameter is required");
        }
        TokenValidator validator = validatorByType.get(type.toLowerCase(Locale.ROOT));
        if (validator == null) {
            throw ApplicationException.badRequest("TOKEN_TYPE_NOT_SUPPORTED",
                    "type '" + type + "' is not supported — allowed: " + validatorByType.keySet());
        }
        return validator.validate(ctx, authorizationHeader, deviceId);
    }

    // --- helpers ---

    private UserSession requireActiveByRefreshToken(RequestBaseData ctx, String refreshToken) {
        FilterRequest filter = new FilterRequest();
        filter.getFilters().add(new FilterCriterion(
                "sessionTokens.refreshToken", FilterOperator.JSON_EQ, refreshToken, false));
        filter.getFilters().add(new FilterCriterion(
                "active", FilterOperator.EQ, true, false));
        filter.setSize(1);

        PageResponse<UserSession> page = sessionService.filter(ctx, filter);
        if (page.getContent().isEmpty()) {
            throw ApplicationException.notFound("INVALID_REFRESH_TOKEN", "refresh token not recognized");
        }
        return page.getContent().getFirst();
    }

    /**
     * Build the JWT's extra claim block — the full auth response without {@code status}:
     * profile {phoneNumber, names}, role {id, name}, deployment {zone, location}, supervisor {id, msisdn, names}.
     */
    private static Map<String, Object> buildAuthClaims(MisicLegacyFieldAgentResponse agent, String names) {
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("phoneNumber", agent.phoneNumber());
        profile.put("names", names);

        Map<String, Object> role = new LinkedHashMap<>();
        role.put("id", agent.roleId());
        role.put("name", agent.roleName());

        Map<String, Object> zone = new LinkedHashMap<>();
        zone.put("id", agent.agentZoneId());
        zone.put("name", agent.agentZoneName());
        Map<String, Object> location = new LinkedHashMap<>();
        location.put("id", agent.locationId());
        location.put("name", agent.locationName());
        Map<String, Object> deployment = new LinkedHashMap<>();
        deployment.put("zone", zone);
        deployment.put("location", location);

        Map<String, Object> supervisor = new LinkedHashMap<>();
        supervisor.put("id", agent.supervisorId());
        supervisor.put("msisdn", agent.supervisorMsisdn());
        supervisor.put("names", agent.supervisorNames());

        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("profile", profile);
        claims.put("role", role);
        claims.put("deployment", deployment);
        claims.put("supervisor", supervisor);
        return claims;
    }

    /**
     * Rebuild the embedded claim tree from the stored session JsonNodes (used by refresh,
     * which doesn't re-call the upstream).
     */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> buildAuthClaimsFromSession(UserSession session) {
        Map<String, Object> claims = new LinkedHashMap<>();
        if (session.getProfile() != null) {
            Map<String, Object> p = UtilSerializer.fromJsonNode(session.getProfile(), Map.class);
            Map<String, Object> profile = new LinkedHashMap<>();
            if (p != null) {
                profile.put("phoneNumber", p.get("msisdn"));
                profile.put("names", p.get("names"));
            }
            claims.put("profile", profile);
        }
        if (session.getRole() != null) {
            claims.put("role", UtilSerializer.fromJsonNode(session.getRole(), Map.class));
        }
        if (session.getDeployment() != null) {
            Map<String, Object> deployment = UtilSerializer.fromJsonNode(session.getDeployment(), Map.class);
            if (deployment != null) {
                Map<String, Object> narrow = new LinkedHashMap<>();
                if (deployment.get("zone") != null) narrow.put("zone", deployment.get("zone"));
                if (deployment.get("location") != null) narrow.put("location", deployment.get("location"));
                claims.put("deployment", narrow);
                if (deployment.get("supervisor") != null) {
                    claims.put("supervisor", deployment.get("supervisor"));
                }
            }
        }
        return claims;
    }

    private static JsonNode buildTokensNode(String type, String access, String refresh, int ttlSec) {
        Map<String, Object> tokens = new LinkedHashMap<>();
        tokens.put("type", type);
        tokens.put("accessToken", access);
        tokens.put("refreshToken", refresh);
        tokens.put("expiresInSec", ttlSec);
        return UtilSerializer.toJsonNode(tokens);
    }

    private static StatusBlock toStatusBlock(MisicLegacyStatus s) {
        return new StatusBlock(s.code() == null ? 0 : s.code(), nullSafe(s.desc()));
    }

    private static String currentUser(RequestBaseData ctx) {
        return UtilJwt.auditSubject(ctx == null ? null : ctx.authorization());
    }

    private static String nullSafe(String s) {
        return s == null ? "" : s;
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }
}
