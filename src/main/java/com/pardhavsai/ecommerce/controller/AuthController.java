package com.pardhavsai.ecommerce.controller;

import com.pardhavsai.ecommerce.entity.User;
import com.pardhavsai.ecommerce.repository.UserRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final AuthenticationManager authentication;
    private final JwtEncoder jwt;
    public AuthController(UserRepository users, PasswordEncoder passwords, AuthenticationManager authentication, JwtEncoder jwt){
        this.users=users; this.passwords=passwords; this.authentication=authentication; this.jwt=jwt;
    }
    public record Registration(@NotBlank String name,@NotBlank @Email String email,@NotBlank @Size(min=8,max=72) String password){}
    public record Login(@NotBlank @Email String email,@NotBlank @Size(max=72) String password){}
    public record Token(String accessToken,String tokenType,long expiresIn){}
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public User register(@Valid @RequestBody Registration request){
        String email=request.email().trim().toLowerCase(Locale.ROOT);
        if(request.password().getBytes(StandardCharsets.UTF_8).length>72)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Password exceeds 72 UTF-8 bytes");
        if(users.findByEmail(email).isPresent())
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Email already registered");
        User user=new User(request.name(),email);
        user.setPasswordHash(passwords.encode(request.password()));
        user.setRole("USER");
        return users.save(user);
    }
    @PostMapping("/login")
    public Token login(@Valid @RequestBody Login request){
        if(request.password().getBytes(StandardCharsets.UTF_8).length>72)
            throw new BadCredentialsException("Invalid credentials");
        var auth=authentication.authenticate(new UsernamePasswordAuthenticationToken(
            request.email().trim().toLowerCase(Locale.ROOT),request.password()));
        Instant now=Instant.now();
        var account=users.findByEmail(auth.getName()).orElseThrow(() -> new BadCredentialsException("Invalid credentials"));
        var claims=JwtClaimsSet.builder().issuer("ecommerce-backend").subject(account.getId().toString())
            .issuedAt(now).expiresAt(now.plusSeconds(3600)).build();
        var header=JwsHeader.with(MacAlgorithm.HS256).build();
        return new Token(jwt.encode(JwtEncoderParameters.from(header,claims)).getTokenValue(),"Bearer",3600);
    }
}
