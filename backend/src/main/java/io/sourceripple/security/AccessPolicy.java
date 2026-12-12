package io.sourceripple.security;

import io.sourceripple.entity.enums.RoleName;
import io.sourceripple.exception.ForbiddenException;
import io.sourceripple.exception.NotFoundException;
import io.sourceripple.repository.ChangeEventRepository;
import io.sourceripple.repository.DependencyRepository;
import io.sourceripple.repository.ImpactRepository;
import io.sourceripple.repository.OrganizationRepository;
import io.sourceripple.repository.ProjectRepository;
import io.sourceripple.repository.WatchRepository;
import io.sourceripple.repository.WebhookEndpointRepository;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiPredicate;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Checks that the signed in user belongs to the organization that owns a resource.
 * A user outside the organization gets 404 instead of 403, so ids from other workspaces stay hidden.
 * A project API key reaches only the resources of its own project, and never organizations or members.
 */
@Component("access")
public class AccessPolicy {

    private final OrganizationRepository organizations;
    private final ProjectRepository projects;
    private final WatchRepository watches;
    private final DependencyRepository dependencies;
    private final ChangeEventRepository changes;
    private final ImpactRepository impacts;
    private final WebhookEndpointRepository webhooks;

    public AccessPolicy(
            OrganizationRepository organizations,
            ProjectRepository projects,
            WatchRepository watches,
            DependencyRepository dependencies,
            ChangeEventRepository changes,
            ImpactRepository impacts,
            WebhookEndpointRepository webhooks) {
        this.organizations = organizations;
        this.projects = projects;
        this.watches = watches;
        this.dependencies = dependencies;
        this.changes = changes;
        this.impacts = impacts;
        this.webhooks = webhooks;
    }

    public void requireMember(UUID organizationId) {
        requireMembership(organizationId, peopleOnly(currentUser()));
    }

    public void requireOwner(UUID organizationId) {
        AuthenticatedUser user = peopleOnly(currentUser());
        requireMembership(organizationId, user);
        requireRole(user, RoleName.MAINTAINER);

        if (!organizations.existsByIdAndOwnerId(organizationId, user.getId())) {
            throw new ForbiddenException("Only the organization owner can do this.");
        }
    }

    public void requireProjectMember(UUID projectId) {
        if (checkedAsKey(projectId, UUID::equals)) {
            return;
        }

        requireMemberOf(projectId == null ? Optional.empty() : projects.findOrganizationIdById(projectId));
    }

    public void requireWatchMember(UUID watchId) {
        if (checkedAsKey(watchId, watches::existsByIdAndProjectId)) {
            return;
        }

        requireMemberOf(watchId == null ? Optional.empty() : watches.findOrganizationIdById(watchId));
    }

    public void requireDependencyMember(UUID dependencyId) {
        if (checkedAsKey(dependencyId, dependencies::existsByIdAndWatchProjectId)) {
            return;
        }

        requireMemberOf(dependencyId == null ? Optional.empty() : dependencies.findOrganizationIdById(dependencyId));
    }

    public void requireChangeMember(UUID changeId) {
        if (checkedAsKey(changeId, changes::isWatchedByProject)) {
            return;
        }

        requireMemberOf(changeId == null ? Optional.empty() : changes.findOrganizationIdById(changeId));
    }

    public void requireImpactMember(UUID impactId) {
        if (checkedAsKey(impactId, impacts::existsByIdAndProjectId)) {
            return;
        }

        requireMemberOf(impactId == null ? Optional.empty() : impacts.findOrganizationIdById(impactId));
    }

    public void requireWebhookMember(UUID webhookId) {
        if (checkedAsKey(webhookId, (id, project) -> false)) {
            return;
        }

        requireMemberOf(webhookId == null ? Optional.empty() : webhooks.findOrganizationIdById(webhookId));
    }

    public void requireProjectWriter(UUID projectId) {
        requireProjectMember(projectId);
        requireRole(currentUser(), RoleName.MAINTAINER);
    }

    // Called from @PreAuthorize, which needs a boolean result.
    public boolean canWriteProject(UUID projectId) {
        requireProjectWriter(projectId);
        return true;
    }

    // The project an API key is limited to. Empty for people signed in with a session.
    public Optional<UUID> keyProject() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof ApiKeyPrincipal key
                ? Optional.of(key.projectId())
                : Optional.empty();
    }

    // Returns false for people. For an API key it checks the resource is in the key's project.
    private boolean checkedAsKey(UUID resourceId, BiPredicate<UUID, UUID> inProject) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof ApiKeyPrincipal key)) {
            return false;
        }

        if (resourceId == null || !inProject.test(resourceId, key.projectId())) {
            throw notFound();
        }
        return true;
    }

    // Organizations and members are never reachable with a project key.
    private static AuthenticatedUser peopleOnly(AuthenticatedUser user) {
        if (user instanceof ApiKeyPrincipal) {
            throw notFound();
        }
        return user;
    }

    private void requireMemberOf(Optional<UUID> organizationId) {
        requireMembership(organizationId.orElseThrow(AccessPolicy::notFound), currentUser());
    }

    private void requireMembership(UUID organizationId, AuthenticatedUser user) {
        if (organizationId == null || !organizations.existsByIdAndMembersId(organizationId, user.getId())) {
            throw notFound();
        }
    }

    private static void requireRole(AuthenticatedUser user, RoleName role) {
        if (!user.hasRole(role)) {
            throw new ForbiddenException("This action requires the " + role + " role.");
        }
    }

    private static AuthenticatedUser currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || !(authentication.getPrincipal() instanceof AuthenticatedUser user)) {
            throw new InsufficientAuthenticationException("Authentication is required.");
        }

        return user;
    }

    private static NotFoundException notFound() {
        return new NotFoundException("The resource was not found.");
    }
}
