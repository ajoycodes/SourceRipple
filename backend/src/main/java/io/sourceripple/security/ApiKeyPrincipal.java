package io.sourceripple.security;

import java.io.Serial;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

// A caller signed in with a project API key. It acts as the user who made the key, so audit columns
// stay meaningful, but it has no roles and only reaches resources of its own project.
public class ApiKeyPrincipal extends AuthenticatedUser {

    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID keyId;
    private final UUID projectId;
    private final Set<String> scopes;

    public ApiKeyPrincipal(UUID keyId, UUID projectId, UUID createdBy, String keyPrefix, Set<String> scopes) {
        super(createdBy, "api-key:" + keyPrefix, null, true, List.of(new SimpleGrantedAuthority("API_KEY")));
        this.keyId = keyId;
        this.projectId = projectId;
        this.scopes = Set.copyOf(scopes);
    }

    public UUID keyId() {
        return keyId;
    }

    public UUID projectId() {
        return projectId;
    }

    public Set<String> scopes() {
        return scopes;
    }
}
