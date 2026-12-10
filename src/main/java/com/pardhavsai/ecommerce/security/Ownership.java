package com.pardhavsai.ecommerce.security;

import com.pardhavsai.ecommerce.repository.*;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

@Component("ownership")
public class Ownership {
    private final UserRepository users;
    private final CartItemRepository items;
    private final OrderRepository orders;
    public Ownership(UserRepository users, CartItemRepository items, OrderRepository orders){
        this.users=users; this.items=items; this.orders=orders;
    }
    public boolean user(Authentication auth, Long id){
        return users.findByEmail(auth.getName()).map(u -> u.getId().equals(id)).orElse(false);
    }
    public boolean cartItem(Authentication auth, Long id){
        return items.findById(id).map(i -> user(auth,i.getCart().getUser().getId())).orElse(false);
    }
    public boolean order(Authentication auth, Long id){
        return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"))
            || orders.findById(id).map(o -> user(auth,o.getUser().getId())).orElse(false);
    }
}
