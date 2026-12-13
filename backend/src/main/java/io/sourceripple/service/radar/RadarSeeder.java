package io.sourceripple.service.radar;

import io.sourceripple.config.SourceRippleProperties;
import io.sourceripple.dto.organization.CreateOrganizationRequest;
import io.sourceripple.dto.organization.OrganizationResponse;
import io.sourceripple.dto.project.CreateProjectRequest;
import io.sourceripple.dto.watch.CreateWatchRequest;
import io.sourceripple.entity.Project;
import io.sourceripple.entity.User;
import io.sourceripple.entity.enums.RoleName;
import io.sourceripple.entity.enums.WatchMode;
import io.sourceripple.repository.ProjectRepository;
import io.sourceripple.repository.RoleRepository;
import io.sourceripple.repository.UserRepository;
import io.sourceripple.security.AuthenticatedUser;
import io.sourceripple.service.fetch.UrlCanonicalizer;
import io.sourceripple.service.organization.OrganizationService;
import io.sourceripple.service.project.ProjectService;
import io.sourceripple.service.watch.WatchService;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ResourceLoader;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Creates the public radar workspace: one project that watches the vendor pages listed in radar/pages.json. It
 * runs once at start-up on its own thread, because adding a watch fetches the page, and it only adds what is
 * missing. Every fetch goes through the normal fetcher, so robots.txt, the host gap and the size limits apply.
 */
@Component
@ConditionalOnProperty(name = "sourceripple.radar.enabled", havingValue = "true")
public class RadarSeeder {

    static final String OWNER_EMAIL = "radar@sourceripple.local";
    static final String ORGANIZATION_NAME = "Public radar";
    static final String PROJECT_NAME = "Vendor API docs";
    private static final long SEED_LOCK = 198080201L;

    private static final Logger log = LoggerFactory.getLogger(RadarSeeder.class);

    private final UserRepository users;
    private final RoleRepository roles;
    private final ProjectRepository projectRepository;
    private final OrganizationService organizations;
    private final ProjectService projects;
    private final WatchService watches;
    private final UrlCanonicalizer urls;
    private final PasswordEncoder passwords;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final JsonMapper json;
    private final ResourceLoader resources;
    private final SourceRippleProperties.Radar settings;
    private final Clock clock;

    public RadarSeeder(
            UserRepository users,
            RoleRepository roles,
            ProjectRepository projectRepository,
            OrganizationService organizations,
            ProjectService projects,
            WatchService watches,
            UrlCanonicalizer urls,
            PasswordEncoder passwords,
            JdbcTemplate jdbc,
            PlatformTransactionManager transactionManager,
            JsonMapper json,
            ResourceLoader resources,
            SourceRippleProperties properties,
            Clock clock) {
        this.users = users;
        this.roles = roles;
        this.projectRepository = projectRepository;
        this.organizations = organizations;
        this.projects = projects;
        this.watches = watches;
        this.urls = urls;
        this.passwords = passwords;
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactionManager);
        this.json = json;
        this.resources = resources;
        this.settings = properties.radar();
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        Thread.ofVirtual().name("radar-seeder").start(this::seed);
    }

    public void seed() {
        SecurityContext before = SecurityContextHolder.getContext();
        try {
            AuthenticatedUser owner = transaction.execute(status -> owner());
            signInAs(owner);
            UUID projectId = transaction.execute(status -> project(owner.getId()));
            jdbc.update("""
                    INSERT INTO app_settings (key, value, updated_at) VALUES (?, CAST(? AS jsonb), now())
                    ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = now()
                    """, RadarService.PROJECT_KEY, json.writeValueAsString(Map.of("projectId", projectId)));

            int added = addMissingWatches(projectId, owner.getId());
            log.info("Radar watches {} pages ({} added now)", pages().size(), added);
        } catch (RuntimeException failure) {
            log.warn("Radar seeding stopped ({})", failure.getClass().getSimpleName());
        } finally {
            SecurityContextHolder.setContext(before);
        }
    }

    private AuthenticatedUser owner() {
        lock();
        User user = users.findByEmailIgnoreCase(OWNER_EMAIL).orElseGet(() -> {
            // Nobody signs in as the radar. Its password is random and never stored or shown.
            byte[] secret = new byte[32];
            new SecureRandom().nextBytes(secret);
            User created = new User(OWNER_EMAIL,
                    passwords.encode(Base64.getEncoder().encodeToString(secret)), "Public radar", clock.instant());
            created.addRole(roles.findByName(RoleName.MAINTAINER).orElseThrow());
            return users.save(created);
        });

        return new AuthenticatedUser(user.getId(), user.getEmail(), null, true,
                AuthenticatedUser.authoritiesOf(user.roleNames()));
    }

    private UUID project(UUID ownerId) {
        lock();
        UUID organizationId = organizations.allOf(ownerId).stream()
                .filter(organization -> organization.owner() && ORGANIZATION_NAME.equals(organization.name()))
                .map(OrganizationResponse::id)
                .findFirst()
                .orElseGet(() -> organizations.create(new CreateOrganizationRequest(ORGANIZATION_NAME), ownerId).id());

        return projectRepository
                .findFirstByOrganizationIdAndNameAndArchivedAtIsNullOrderByCreatedAt(organizationId, PROJECT_NAME)
                .map(Project::getId)
                .orElseGet(() -> projects.create(organizationId, new CreateProjectRequest(PROJECT_NAME, null)).id());
    }

    private int addMissingWatches(UUID projectId, UUID ownerId) {
        Set<String> watched = watches.list(projectId, 0, 100).items().stream()
                .map(watch -> watch.canonicalUrl())
                .collect(Collectors.toSet());

        int added = 0;
        for (RadarPage page : pages()) {
            if (watched.contains(urls.canonicalize(page.url()).value())) {
                continue;
            }

            try {
                watches.create(projectId, new CreateWatchRequest(page.url(), page.name(), WatchMode.WHOLE_PAGE,
                        List.of(), settings.intervalHours(), false), ownerId);
                added++;
            } catch (RuntimeException failure) {
                log.warn("Radar could not watch {} ({})", page.url(), failure.getMessage());
            }
        }
        return added;
    }

    List<RadarPage> pages() {
        try (var in = resources.getResource(settings.pages()).getInputStream()) {
            return json.readValue(in, new TypeReference<List<RadarPage>>() {});
        } catch (IOException unreadable) {
            throw new IllegalStateException(settings.pages() + " could not be read", unreadable);
        }
    }

    // Two instances starting at once wait for each other, so the radar is created once.
    private void lock() {
        jdbc.queryForObject("select 1 from pg_advisory_xact_lock(?::bigint)", Integer.class, SEED_LOCK);
    }

    private static void signInAs(AuthenticatedUser user) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));
        SecurityContextHolder.setContext(context);
    }

    record RadarPage(String name, String url) {}
}
