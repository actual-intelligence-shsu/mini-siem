package edu.shsu.minisiem.access;

import org.springframework.web.server.ResponseStatusException;
import org.springframework.stereotype.Component;
import org.springframework.http.HttpStatus;

@Component
public class AccessPolicy {

    private final AppUserStorage appUserStorage;
    public AccessPolicy(AppUserStorage appUserStorage) {
        this.appUserStorage = appUserStorage;
    }

    public void requireAnalyst(UserPrincipal user) {
        AppUser currentUser = requireAuthenticated(user);

        if (!"ANALYST".equals(currentUser.getRole()) && !"ADMIN".equals(currentUser.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Role Not Correct");
        }
    }

    public void requireAdmin(UserPrincipal user) {
        AppUser currentUser = requireAuthenticated(user);
        if (!"ADMIN".equals(currentUser.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Role Not Correct");
        }
    }

    public AppUser currentUser(UserPrincipal user) {
        return requireAuthenticated(user);
    }

    private AppUser requireAuthenticated(UserPrincipal user) {
        if (user == null || user.userId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                "Authentication Required");
        }
        // check the latest account in the database, this lets an admin disable an account even if that user is still signed in
        AppUser currentUser = appUserStorage.findById(user.userId())
            .orElse(null);

        if (currentUser == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
            "Account not Available");
        }



        if(!currentUser.isActive()){
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Authentication Inactive");
        }
        return currentUser;
    }
    public boolean isActiveAdmin(UserPrincipal user) {
        AppUser currentUser = findCurrentUser(user);

        return currentUser != null && currentUser.isActive() && "ADMIN".equals(currentUser.getRole());
    }
    public boolean isActiveAnalystOrAdmin(UserPrincipal user) {
        AppUser currentUser = findCurrentUser(user);
        if (currentUser == null || !currentUser.isActive()) {
            return false;
        }

        return "ADMIN".equals(currentUser.getRole())||"ANALYST".equals(currentUser.getRole());
    }

    private AppUser findCurrentUser(UserPrincipal user) {
        if(user == null || user.userId() == null){
            return null;
        }
        return appUserStorage.findById(user.userId())
            .orElse(null);
    }

    public void requireSession(UserPrincipal user) {
        if (user == null || user.userId() == null) {
            throw new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Authentication Required"
            );
        }
    }
}
