package com.pardhavsai.ecommerce.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

@Entity
@Table(name = "users")
public class User {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @NotBlank @Column(nullable = false) private String name;
    @NotBlank @Email @Column(nullable = false, unique = true) private String email;

    @com.fasterxml.jackson.annotation.JsonIgnore
    private String passwordHash;
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String role;
    @com.fasterxml.jackson.annotation.JsonIgnore
    public String getPasswordHash(){return passwordHash;}
    public void setPasswordHash(String value){passwordHash=value;}
    @com.fasterxml.jackson.annotation.JsonIgnore
    public String getRole(){return role;}
    public void setRole(String value){role=value;}

    public User() {}
    public User(String name, String email) { this.name=name; this.email=email; }
    public Long getId(){return id;} public String getName(){return name;} public String getEmail(){return email;}
    public void setName(String name){this.name=name;} public void setEmail(String email){this.email=email;}
}
