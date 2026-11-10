package edu.shsu.minisiem.access;


public record UserPrincipal(
    Long userId,
    String username,
    String role,
    boolean active

){}


