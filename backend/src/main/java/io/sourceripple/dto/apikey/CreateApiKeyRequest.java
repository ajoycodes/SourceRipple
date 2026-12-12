package io.sourceripple.dto.apikey;

import io.sourceripple.entity.enums.ApiKeyScope;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.Set;

public record CreateApiKeyRequest(@NotBlank @Size(max = 100) String name, @NotEmpty Set<ApiKeyScope> scopes) {}
