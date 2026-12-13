package io.sourceripple.integration.apikey;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.sourceripple.support.AbstractIntegrationTest;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class ApiKeyAccessIT extends AbstractIntegrationTest {

    private Cookie maintainer;
    private String projectA;
    private String projectB;
    private String keyId;
    private String key;

    @BeforeEach
    void setUp() throws Exception {
        maintainer = registerAndLogin("MAINTAINER");
        String organization = createOrganization(maintainer, "Keys");
        projectA = createProject(maintainer, organization, "Checkout");
        projectB = createProject(maintainer, organization, "Billing");
        String created = postJson("/api/v1/projects/" + projectA + "/api-keys", maintainer,
                "{\"name\":\"CI agent\",\"scopes\":[\"READ\"]}")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        keyId = JsonPath.read(created, "$.id");
        key = JsonPath.read(created, "$.key");
    }

    @Test
    void keyReadsOnlyItsOwnProject() throws Exception {
        mvc.perform(withKey(get("/api/v1/projects/{id}", projectA)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Checkout"));
        mvc.perform(withKey(get("/api/v1/projects/{id}/impacts", projectA))).andExpect(status().isOk());
        mvc.perform(withKey(get("/api/v1/projects/{id}", projectB)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error").value("NOT_FOUND"));
        mvc.perform(withKey(get("/api/v1/projects/{id}/impacts", projectB))).andExpect(status().isNotFound());
    }

    @Test
    void keyNeverReachesPeopleOrganizationsOrWrites() throws Exception {
        mvc.perform(withKey(get("/api/v1/organizations"))).andExpect(status().isForbidden());
        mvc.perform(withKey(get("/api/v1/admin/users"))).andExpect(status().isForbidden());
        mvc.perform(withKey(get("/api/v1/projects/{id}/api-keys", projectA))).andExpect(status().isForbidden());
        mvc.perform(withKey(post("/api/v1/projects/{id}/watches", projectA)
                        .contentType(MediaType.APPLICATION_JSON).content("{}")))
                .andExpect(status().isForbidden());
    }

    @Test
    void revokedOrUnknownKeyIsUnauthorized() throws Exception {
        mvc.perform(get("/api/v1/projects/{id}/api-keys", projectA).cookie(maintainer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].prefix").value(key.substring(3, 11)))
                .andExpect(jsonPath("$[0].key").doesNotExist());
        mvc.perform(delete("/api/v1/api-keys/{id}", keyId).cookie(maintainer).with(xsrf()))
                .andExpect(status().isNoContent());

        mvc.perform(withKey(get("/api/v1/projects/{id}", projectA)))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error").value("UNAUTHENTICATED"));
        mvc.perform(get("/api/v1/projects/{id}", projectA)
                        .header("Authorization", "Bearer sr_abcdefgh_" + "x".repeat(43)))
                .andExpect(status().isUnauthorized());
    }

    private MockHttpServletRequestBuilder withKey(MockHttpServletRequestBuilder request) {
        return request.header("Authorization", "Bearer " + key);
    }
}
