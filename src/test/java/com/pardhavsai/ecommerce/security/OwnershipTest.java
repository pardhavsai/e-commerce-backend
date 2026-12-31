package com.pardhavsai.ecommerce.security;

import com.pardhavsai.ecommerce.entity.User;
import com.pardhavsai.ecommerce.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OwnershipTest {
    @Test void userCannotAccessAnotherAccount(){
        UserRepository users=mock(UserRepository.class);
        User user=mock(User.class);
        when(user.getId()).thenReturn(1L);
        when(users.findByEmail("customer@example.com")).thenReturn(Optional.of(user));
        Ownership ownership=new Ownership(users,mock(CartItemRepository.class),mock(OrderRepository.class));
        var auth=new UsernamePasswordAuthenticationToken("customer@example.com",null,List.of(new SimpleGrantedAuthority("ROLE_USER")));
        assertTrue(ownership.user(auth,1L));
        assertFalse(ownership.user(auth,2L));
        assertFalse(ownership.cartItem(auth,2L));
        assertFalse(ownership.order(auth,2L));
    }
}
