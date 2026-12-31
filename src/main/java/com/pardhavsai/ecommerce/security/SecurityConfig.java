package com.pardhavsai.ecommerce.security;

import com.pardhavsai.ecommerce.repository.UserRepository;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;
import java.time.Instant;
import java.util.Objects;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.*;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.server.resource.authentication.*;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    @Bean PasswordEncoder passwordEncoder(){return new BCryptPasswordEncoder();}
    @Bean UserDetailsService userDetailsService(UserRepository users){
        return email -> users.findByEmail(email)
            .filter(u -> u.getPasswordHash()!=null && ("USER".equals(u.getRole()) || "ADMIN".equals(u.getRole())))
            .map(u -> User.withUsername(u.getEmail()).password(u.getPasswordHash()).roles(u.getRole()).build())
            .orElseThrow(() -> new UsernameNotFoundException("Invalid credentials"));
    }
    @Bean AuthenticationManager authenticationManager(UserDetailsService users, PasswordEncoder encoder){
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }
    @Bean SecretKeySpec jwtKey(@Value("${app.jwt.secret}") String secret){
        byte[] bytes = Base64.getDecoder().decode(secret);
        if(bytes.length < 32) throw new IllegalStateException("JWT_SECRET must contain at least 32 random bytes encoded in Base64");
        return new SecretKeySpec(bytes,"HmacSHA256");
    }
    @Bean JwtEncoder jwtEncoder(SecretKeySpec key){return new NimbusJwtEncoder(new ImmutableSecret<>(key));}
    @Bean JwtDecoder jwtDecoder(SecretKeySpec key){
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer("ecommerce-backend"),
            new JwtClaimValidator<Instant>(JwtClaimNames.EXP, Objects::nonNull)));
        return decoder;
    }
    @Bean SecurityFilterChain security(HttpSecurity http, UserRepository users) throws Exception {
        http.csrf(csrf -> csrf.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a
                .requestMatchers(HttpMethod.POST,"/api/auth/register","/api/auth/login").permitAll()
                .requestMatchers(HttpMethod.GET,"/api/products","/api/products/**").permitAll()
                .requestMatchers("/api/products","/api/products/**","/api/users","/api/users/**").hasRole("ADMIN")
                .requestMatchers("/api/orders").hasRole("ADMIN")
                .requestMatchers(HttpMethod.PATCH,"/api/orders/*/status").hasRole("ADMIN")
                .requestMatchers("/api/carts/**","/api/orders/**").hasAnyRole("USER","ADMIN")
                .anyRequest().denyAll())
            .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(jwt -> {
                try {
                    var account = users.findById(Long.valueOf(jwt.getSubject()))
                        .filter(u -> u.getPasswordHash()!=null && ("USER".equals(u.getRole()) || "ADMIN".equals(u.getRole())))
                        .orElseThrow(() -> new UsernameNotFoundException("Invalid token"));
                    UserDetails user = User.withUsername(account.getEmail()).password(account.getPasswordHash()).roles(account.getRole()).build();
                    return new JwtAuthenticationToken(jwt,user.getAuthorities(),user.getUsername());
                } catch (UsernameNotFoundException | IllegalArgumentException ex) {
                    throw new org.springframework.security.oauth2.core.OAuth2AuthenticationException("invalid_token");
                }
            })));
        return http.build();
    }
}
