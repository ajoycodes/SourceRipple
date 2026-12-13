package io.sourceripple.controller;

import io.sourceripple.dto.apikey.ApiKeyResponse;
import io.sourceripple.dto.apikey.CreateApiKeyRequest;
import io.sourceripple.service.apikey.ApiKeyService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class ApiKeyController {

    private final ApiKeyService keys;

    public ApiKeyController(ApiKeyService keys) {
        this.keys = keys;
    }

    @PostMapping("/projects/{projectId}/api-keys")
    public ResponseEntity<ApiKeyResponse> create(@PathVariable UUID projectId,
            @Valid @RequestBody CreateApiKeyRequest request) {
        ApiKeyResponse created = keys.create(projectId, request);
        return ResponseEntity.created(URI.create("/api/v1/projects/" + projectId + "/api-keys")).body(created);
    }

    @GetMapping("/projects/{projectId}/api-keys")
    public List<ApiKeyResponse> list(@PathVariable UUID projectId) {
        return keys.list(projectId);
    }

    @DeleteMapping("/api-keys/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable UUID id) {
        keys.revoke(id);
    }
}
