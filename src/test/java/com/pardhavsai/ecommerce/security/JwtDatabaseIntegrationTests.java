package com.pardhavsai.ecommerce.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pardhavsai.ecommerce.repository.UserRepository;
import com.pardhavsai.ecommerce.repository.ProductRepository;
import com.pardhavsai.ecommerce.repository.OrderRepository;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.show-sql=false"
})
@AutoConfigureMockMvc
class JwtDatabaseIntegrationTests {
    private static final String PASSWORD = "LocalTest123!";
    private static final String DATABASE = "jdbc:h2:mem:security_" +
        UUID.randomUUID().toString().replace("-", "") + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
    private static final String SECRET;
    static {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        SECRET = Base64.getEncoder().encodeToString(bytes);
    }

    @DynamicPropertySource
    static void isolatedProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> DATABASE);
        registry.add("app.jwt.secret", () -> SECRET);
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired ProductRepository products;
    @Autowired OrderRepository orders;
    @Autowired PasswordEncoder passwords;
    @Autowired JwtEncoder encoder;
    @Autowired JwtDecoder decoder;

    record Account(long id, String email, String token) {
        String bearer() { return "Bearer " + token; }
    }

    private String email() { return UUID.randomUUID() + "@example.test"; }

    private JsonNode body(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }

    private long register(String email) throws Exception {
        return body(mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("name", "Test customer", "email", email, "password", PASSWORD,
                "role", "ADMIN", "passwordHash", "injected"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.passwordHash").doesNotExist())
            .andExpect(jsonPath("$.role").doesNotExist())
            .andReturn()).get("id").asLong();
    }

    private String login(String email) throws Exception {
        return body(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.tokenType").value("Bearer"))
            .andExpect(jsonPath("$.expiresIn").value(3600))
            .andReturn()).get("accessToken").asText();
    }

    private Account account(boolean admin) throws Exception {
        String email = email();
        long id = register(email);
        if (admin) {
            var user = users.findById(id).orElseThrow();
            user.setRole("ADMIN");
            users.saveAndFlush(user);
        }
        return new Account(id, email, login(email));
    }

    private long product(Account admin, int stock) throws Exception {
        return body(mvc.perform(post("/api/products").header("Authorization", admin.bearer())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("name", "Keyboard", "price", 100, "stock", stock))))
            .andExpect(status().isOk()).andReturn()).get("id").asLong();
    }

    private long add(Account owner, long productId, int quantity) throws Exception {
        return body(mvc.perform(post("/api/carts/{id}/items", owner.id())
            .header("Authorization", owner.bearer()).param("productId", Long.toString(productId))
            .param("quantity", Integer.toString(quantity)))
            .andExpect(status().isOk()).andReturn()).get("id").asLong();
    }

    private String signed(long id, String issuer, Instant expires) {
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer(issuer).subject(Long.toString(id))
            .issuedAt(now.minusSeconds(600));
        if (expires != null) claims.expiresAt(expires);
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),
            claims.build())).getTokenValue();
    }

    @Test void registrationPersistsBcryptAndLoginReturnsRealSignedJwt() throws Exception {
        Account a = account(false);
        var user = users.findById(a.id()).orElseThrow();
        assertThat(user.getRole()).isEqualTo("USER");
        assertThat(user.getPasswordHash()).isNotEqualTo(PASSWORD);
        assertThat(passwords.matches(PASSWORD, user.getPasswordHash())).isTrue();
        Jwt token = decoder.decode(a.token());
        assertThat(token.getSubject()).isEqualTo(Long.toString(a.id()));
        assertThat(token.getClaimAsString(JwtClaimNames.ISS)).isEqualTo("ecommerce-backend");
        assertThat(token.getExpiresAt()).isAfter(Instant.now());
        mvc.perform(get("/api/carts/{id}/items", a.id()).header("Authorization", a.bearer()))
            .andExpect(status().isOk()).andExpect(content().json("[]"));
    }

    @Test void invalidRegistrationDuplicateAndWrongPasswordAreRejected() throws Exception {
        String address = email();
        register(address);
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("name","Duplicate","email",address.toUpperCase(java.util.Locale.ROOT),"password",PASSWORD))))
            .andExpect(status().isConflict());
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("name","","email","invalid","password","short"))))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("email",address,"password","wrong-password"))))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("email",email(),"password",PASSWORD))))
            .andExpect(status().isUnauthorized());
    }

    @Test void publicProductsButProtectedRoutesRequireAuthentication() throws Exception {
        mvc.perform(get("/api/products")).andExpect(status().isOk());
        mvc.perform(get("/api/carts/1/items")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/orders")).andExpect(status().isUnauthorized());
    }

    @Test void tamperedExpiredMissingExpirationAndWrongIssuerTokensFail() throws Exception {
        Account a = account(false);
        String[] parts = a.token().split("\\.");
        String tampered = parts[0] + "." + parts[1] + "." +
            (parts[2].charAt(0) == 'A' ? "B" : "A") + parts[2].substring(1);
        for (String token : new String[] {tampered, "invalid.token.value",
            signed(a.id(), "ecommerce-backend", Instant.now().minusSeconds(300)),
            signed(a.id(), "ecommerce-backend", null),
            signed(a.id(), "other-issuer", Instant.now().plusSeconds(600))}) {
            mvc.perform(get("/api/carts/{id}/items", a.id()).header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
        }
    }

    @Test void adminPrivilegesAndRoleChangesAreEnforced() throws Exception {
        Account customer = account(false);
        Account admin = account(true);
        String payload = "{\"name\":\"Keyboard\",\"price\":100,\"stock\":5}";
        mvc.perform(post("/api/products").header("Authorization", customer.bearer())
            .contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isForbidden());
        mvc.perform(get("/api/users").header("Authorization", customer.bearer())).andExpect(status().isForbidden());
        mvc.perform(get("/api/orders").header("Authorization", customer.bearer())).andExpect(status().isForbidden());
        mvc.perform(head("/api/orders").header("Authorization", customer.bearer())).andExpect(status().isForbidden());
        long id = product(admin, 5);
        mvc.perform(put("/api/products/{id}", id).header("Authorization", admin.bearer())
            .contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isOk());
        mvc.perform(get("/api/users").header("Authorization", admin.bearer()))
            .andExpect(status().isOk()).andExpect(jsonPath("$[*].passwordHash").isEmpty());
        mvc.perform(get("/api/orders").header("Authorization", admin.bearer())).andExpect(status().isOk());
        mvc.perform(delete("/api/products/{id}", id).header("Authorization", admin.bearer())).andExpect(status().isOk());
        var user = users.findById(admin.id()).orElseThrow();
        user.setRole("USER");
        users.saveAndFlush(user);
        mvc.perform(get("/api/users").header("Authorization", admin.bearer())).andExpect(status().isForbidden());
    }

    @Test void deletedAccountTokenCannotAuthenticateReplacementWithSameEmail() throws Exception {
        Account a = account(false);
        users.deleteById(a.id());
        users.flush();
        long replacement = register(a.email());
        assertThat(replacement).isNotEqualTo(a.id());
        mvc.perform(get("/api/carts/{id}/items", replacement).header("Authorization", a.bearer()))
            .andExpect(status().isUnauthorized());
    }

    @Test void cartCheckoutAndOrderOwnershipWithRealTokens() throws Exception {
        Account owner = account(false), other = account(false), admin = account(true);
        long productId = product(admin, 10);
        mvc.perform(post("/api/carts/{id}", owner.id()).header("Authorization", other.bearer()))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/carts/{id}", owner.id()).header("Authorization", owner.bearer()))
            .andExpect(status().isOk());
        long item = add(owner, productId, 2);
        assertThat(add(owner, productId, 1)).isEqualTo(item);
        mvc.perform(get("/api/carts/{id}/items", owner.id()).header("Authorization", other.bearer()))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/carts/{id}/items", owner.id()).header("Authorization", other.bearer())
            .param("productId", Long.toString(productId))).andExpect(status().isForbidden());
        mvc.perform(patch("/api/carts/items/{id}", item).header("Authorization", other.bearer())
            .param("quantity","1")).andExpect(status().isForbidden());
        mvc.perform(delete("/api/carts/items/{id}", item).header("Authorization", other.bearer()))
            .andExpect(status().isForbidden());
        mvc.perform(patch("/api/carts/items/{id}", item).header("Authorization", owner.bearer())
            .param("quantity","4")).andExpect(status().isOk()).andExpect(jsonPath("$.quantity").value(4));
        mvc.perform(get("/api/carts/{id}/items", owner.id()).header("Authorization", owner.bearer()))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].quantity").value(4));
        mvc.perform(post("/api/orders/checkout/{id}", owner.id()).header("Authorization", other.bearer()))
            .andExpect(status().isForbidden());
        long order = body(mvc.perform(post("/api/orders/checkout/{id}", owner.id()).header("Authorization", owner.bearer()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalAmount").value(400.0))
            .andExpect(jsonPath("$.status").value("PLACED"))
            .andExpect(jsonPath("$.items[0].quantity").value(4))
            .andExpect(jsonPath("$.user.passwordHash").doesNotExist())
            .andReturn()).get("id").asLong();
        assertThat(products.findById(productId).orElseThrow().getStock()).isEqualTo(6);
        mvc.perform(get("/api/carts/{id}/items", owner.id()).header("Authorization", owner.bearer()))
            .andExpect(status().isOk()).andExpect(content().json("[]"));
        mvc.perform(get("/api/orders/{id}", order).header("Authorization", owner.bearer())).andExpect(status().isOk());
        mvc.perform(get("/api/orders/{id}", order).header("Authorization", other.bearer())).andExpect(status().isForbidden());
        mvc.perform(get("/api/orders/user/{id}", owner.id()).header("Authorization", owner.bearer()))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value((int) order));
        mvc.perform(get("/api/orders/user/{id}", owner.id()).header("Authorization", other.bearer())).andExpect(status().isForbidden());
        mvc.perform(get("/api/orders/{id}", order).header("Authorization", admin.bearer())).andExpect(status().isOk());
        mvc.perform(patch("/api/orders/{id}/status", order).header("Authorization", owner.bearer())
            .param("status","SHIPPED")).andExpect(status().isForbidden());
        mvc.perform(patch("/api/orders/{id}/status", order).header("Authorization", admin.bearer())
            .param("status","SHIPPED")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SHIPPED"));
        assertThat(orders.findById(order).orElseThrow().getStatus()).isEqualTo("SHIPPED");
    }

    @Test void stockValidationAndFailedCheckoutPreserveCartAndInventory() throws Exception {
        Account a = account(false), b = account(false), admin = account(true);
        long productId = product(admin, 5);
        mvc.perform(post("/api/carts/{id}/items", a.id()).header("Authorization", a.bearer())
            .param("productId", Long.toString(productId)).param("quantity","0")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/carts/{id}/items", a.id()).header("Authorization", a.bearer())
            .param("productId", Long.toString(productId)).param("quantity","6")).andExpect(status().isBadRequest());
        long first = add(a, productId, 4);
        add(b, productId, 4);
        mvc.perform(post("/api/orders/checkout/{id}", b.id()).header("Authorization", b.bearer()))
            .andExpect(status().isOk());
        mvc.perform(post("/api/orders/checkout/{id}", a.id()).header("Authorization", a.bearer()))
            .andExpect(status().isBadRequest());
        assertThat(products.findById(productId).orElseThrow().getStock()).isEqualTo(1);
        assertThat(orders.findByUserId(a.id())).isEmpty();
        mvc.perform(get("/api/carts/{id}/items", a.id()).header("Authorization", a.bearer()))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].quantity").value(4));
        mvc.perform(delete("/api/carts/items/{id}", first).header("Authorization", a.bearer())).andExpect(status().isOk());
        mvc.perform(post("/api/orders/checkout/{id}", a.id()).header("Authorization", a.bearer()))
            .andExpect(status().isBadRequest());
    }
}
