package com.pardhavsai.ecommerce.security;

import com.pardhavsai.ecommerce.controller.*;
import com.pardhavsai.ecommerce.entity.User;
import com.pardhavsai.ecommerce.repository.*;
import com.pardhavsai.ecommerce.service.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.test.web.servlet.MockMvc;
import java.time.Instant;
import java.util.Optional;
import java.util.List;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

@WebMvcTest(controllers={AuthController.class, ProductController.class, CartController.class, OrderController.class, UserController.class})
@Import({SecurityConfig.class,Ownership.class,SecurityWebTests.TestKeys.class})
class SecurityWebTests {
    @Autowired MockMvc mvc;
    @Autowired PasswordEncoder passwords;
    @MockitoBean UserRepository users;
    @MockitoBean CartItemRepository cartItems;
    @MockitoBean OrderRepository orders;
    @MockitoBean CartService carts;
    @MockitoBean OrderService orderService;
    @MockitoBean ProductService products;
    @MockitoBean UserService userService;

    @TestConfiguration static class TestKeys {
        @Bean SecretKeySpec jwtKey(){return new SecretKeySpec(new byte[32],"HmacSHA256");}
    }
    private void customer(){
        User user=new User("Alice","alice@example.com");
        user.setRole("USER");
        user.setPasswordHash(passwords.encode("password123"));
        when(users.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
    }
    private org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor userToken(){
        customer();
        return jwt().jwt(j->j.subject("alice@example.com")).authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }
    @Test void productsArePublic() throws Exception {
        mvc.perform(get("/api/products")).andExpect(status().isOk());
    }
    @Test void cartRequiresAuthentication() throws Exception {
        mvc.perform(get("/api/carts/2/items")).andExpect(status().isUnauthorized());
    }
    @Test void userCannotWriteProducts() throws Exception {
        mvc.perform(post("/api/products").with(userToken()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"Keyboard\",\"price\":100,\"stock\":3}")).andExpect(status().isForbidden());
    }
    @Test void adminCanWriteProducts() throws Exception {
        mvc.perform(post("/api/products").with(jwt().jwt(j->j.subject("admin@example.com"))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
            .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Keyboard\",\"price\":100,\"stock\":3}"))
            .andExpect(status().isOk());
    }
    @Test void invalidUserCannotAccessCart() throws Exception {
        mvc.perform(get("/api/carts/2/items").with(userToken())).andExpect(status().isForbidden());
    }
    @Test void incorrectLoginReturnsUnauthorized() throws Exception {
        customer();
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"alice@example.com\",\"password\":\"wrongpassword\"}"))
            .andExpect(status().isUnauthorized());
    }
    @Test void registrationNeverExposesPasswordOrRole() throws Exception {
        when(users.save(any(User.class))).thenAnswer(i->i.getArgument(0));
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Alice\",\"email\":\"new@example.com\",\"password\":\"password123\"}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.passwordHash").doesNotExist())
            .andExpect(jsonPath("$.role").doesNotExist());
    }
}
