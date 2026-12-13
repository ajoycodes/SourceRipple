package io.sourceripple.unit.apikey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.sourceripple.dto.apikey.ApiKeyResponse;
import io.sourceripple.dto.apikey.CreateApiKeyRequest;
import io.sourceripple.entity.ApiKey;
import io.sourceripple.entity.enums.ApiKeyScope;
import io.sourceripple.repository.ApiKeyRepository;
import io.sourceripple.security.AccessPolicy;
import io.sourceripple.security.AuthenticatedUser;
import io.sourceripple.service.apikey.ApiKeyService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class ApiKeyServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-20T09:00:00Z");
    private static final UUID PROJECT = UUID.randomUUID();

    private final ApiKeyRepository keys = mock(ApiKeyRepository.class);
    private final ApiKeyService service = new ApiKeyService(keys, mock(AccessPolicy.class),
            Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void signIn() {
        var user = new AuthenticatedUser(UUID.randomUUID(), "maintainer@example.test", null, true, List.of());
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
        when(keys.save(any(ApiKey.class))).thenAnswer(call -> call.getArgument(0));
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void storesOnlyTheHashAndShowsTheKeyOnce() {
        ApiKeyResponse created = service.create(PROJECT, new CreateApiKeyRequest(" CI agent ", Set.of(ApiKeyScope.READ)));

        ArgumentCaptor<ApiKey> saved = ArgumentCaptor.forClass(ApiKey.class);
        verify(keys).save(saved.capture());
        assertThat(created.key()).matches("sr_[a-z0-9]{8}_[A-Za-z0-9_-]{43}").startsWith("sr_" + created.prefix() + "_");
        assertThat(saved.getValue().getKeyHash()).isEqualTo(ApiKeyService.hash(created.key()))
                .doesNotContain(created.key().substring(12));
        assertThat(saved.getValue().getName()).isEqualTo("CI agent");
    }

    @Test
    void validKeyResolvesToItsProjectAndRevokedKeyDoesNot() {
        String plain = service.create(PROJECT, new CreateApiKeyRequest("agent", Set.of(ApiKeyScope.READ))).key();
        ApiKey stored = new ApiKey(PROJECT, "agent", plain.substring(3, 11), ApiKeyService.hash(plain),
                List.of(ApiKeyScope.READ), UUID.randomUUID(), NOW);
        when(keys.findByKeyHash(ApiKeyService.hash(plain))).thenReturn(Optional.of(stored));

        var principal = service.authenticate(plain).orElseThrow();
        assertThat(principal.projectId()).isEqualTo(PROJECT);
        assertThat(principal.scopes()).containsExactly("READ");
        assertThat(stored.getLastUsedAt()).isEqualTo(NOW);

        stored.revoke(NOW);
        assertThat(service.authenticate(plain)).isEmpty();
        assertThat(service.authenticate("sr_short_key")).isEmpty();
        assertThat(service.authenticate(plain.substring(0, plain.length() - 1) + "x")).isEmpty();
    }

    @Test
    void lastUsedIsWrittenAtMostOnceAMinute() {
        ApiKey key = new ApiKey(PROJECT, "agent", "abcdefgh", "hash", List.of(ApiKeyScope.READ), UUID.randomUUID(), NOW);

        assertThat(key.touch(NOW)).isTrue();
        assertThat(key.touch(NOW.plusSeconds(30))).isFalse();
        assertThat(key.touch(NOW.plusSeconds(61))).isTrue();
    }
}
