package com.sentinelbank.common.keycloak;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.sentinelbank.common.keycloak.KeycloakExceptions.KeycloakUnavailableException;
import com.sentinelbank.common.keycloak.KeycloakExceptions.UnknownInKeycloakException;

/**
 * The few calls to Keycloak's admin API that we need: read employees, add a role, remove a role.
 * What a service may really do depends on the permissions of its own Keycloak client.
 */
public class KeycloakClient {

    private static final int PAGE_SIZE = 100;

    public record Account(String username, boolean enabled, Instant createdAt) {
    }

    private record Token(@JsonProperty("access_token") String value, @JsonProperty("expires_in") long expiresIn) {
    }

    private record User(String id, String username, String serviceAccountClientId, boolean enabled, long createdTimestamp) {
    }

    private record Named(String id, String name) {
    }

    private final RestClient http;
    private final KeycloakProperties properties;
    private String token;
    private Instant tokenExpires = Instant.EPOCH;

    public KeycloakClient(KeycloakProperties properties) {
        this.properties = properties;
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        requests.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().baseUrl(properties.baseUrl()).requestFactory(requests).build();
    }

    /** The roles assigned to this employee right now. */
    public Set<String> rolesOf(String username) {
        return call(() -> Arrays.stream(get("/users/{id}/role-mappings/realm", Named[].class, userId(username)))
                .map(Named::name).collect(Collectors.toCollection(TreeSet::new)));
    }

    /** Adding a role the employee already has changes nothing, so this is safe to repeat. */
    public void addRole(String username, String role) {
        changeRole(HttpMethod.POST, username, role);
    }

    /** Removing a role the employee doesn't have changes nothing, so this is safe to repeat. */
    public void removeRole(String username, String role) {
        changeRole(HttpMethod.DELETE, username, role);
    }

    /** All employees who have this role. */
    public List<Account> employeesWithRole(String role) {
        return call(() -> pages("/roles/{role}/users", role).stream()
                .filter(user -> user.serviceAccountClientId() == null)
                .map(user -> new Account(user.username(), user.enabled(), Instant.ofEpochMilli(user.createdTimestamp()))).toList());
    }

    /** Which branches each employee belongs to. Employees without a branch are missing from the map. */
    public Map<String, Set<String>> branchesByEmployee() {
        return call(() -> {
            Map<String, Set<String>> result = new HashMap<>();
            for (Named group : get("/groups?max=1000", Named[].class)) {
                for (User user : pages("/groups/{id}/members", group.id())) {
                    result.computeIfAbsent(user.username(), name -> new TreeSet<>()).add(group.name());
                }
            }
            return result;
        });
    }

    private void changeRole(HttpMethod method, String username, String role) {
        call(() -> {
            String userId = userId(username);
            Named keycloakRole;
            try {
                keycloakRole = get("/roles/{role}", Named.class, role);
            } catch (HttpClientErrorException.NotFound e) {
                throw new UnknownInKeycloakException("Role " + role);
            }
            http.method(method).uri(admin("/users/{id}/role-mappings/realm"), properties.realm(), userId)
                    .headers(headers -> headers.setBearerAuth(token()))
                    .contentType(MediaType.APPLICATION_JSON).body(List.of(keycloakRole))
                    .retrieve().toBodilessEntity();
            return null;
        });
    }

    private String userId(String username) {
        return Arrays.stream(get("/users?exact=true&username={name}", User[].class, username))
                .filter(user -> user.username().equals(username)).map(User::id).findFirst()
                .orElseThrow(() -> new UnknownInKeycloakException("Employee " + username));
    }

    private List<User> pages(String path, String parameter) {
        List<User> all = new ArrayList<>();
        User[] page;
        do {
            page = get(path + "?first={first}&max={max}", User[].class, parameter, all.size(), PAGE_SIZE);
            all.addAll(List.of(page));
        } while (page.length == PAGE_SIZE);
        return all;
    }

    private <T> T get(String path, Class<T> type, Object... parameters) {
        Object[] all = new Object[parameters.length + 1];
        all[0] = properties.realm();
        System.arraycopy(parameters, 0, all, 1, parameters.length);
        return http.get().uri(admin(path), all).headers(headers -> headers.setBearerAuth(token()))
                .retrieve().body(type);
    }

    private static String admin(String path) {
        return "/admin/realms/{realm}" + path;
    }

    /** Logs in with the service's own client, and reuses the token until shortly before it expires. */
    private synchronized String token() {
        if (Instant.now().isAfter(tokenExpires)) {
            LinkedMultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("grant_type", "client_credentials");
            form.add("client_id", properties.clientId());
            form.add("client_secret", properties.clientSecret());
            Token fresh = http.post().uri("/realms/{realm}/protocol/openid-connect/token", properties.realm())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().body(Token.class);
            token = fresh.value();
            tokenExpires = Instant.now().plusSeconds(fresh.expiresIn() - 30);
        }
        return token;
    }

    private static <T> T call(Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientException e) {
            throw new KeycloakUnavailableException(e);
        }
    }
}
