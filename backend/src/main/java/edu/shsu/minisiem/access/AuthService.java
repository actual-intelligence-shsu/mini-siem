package edu.shsu.minisiem.access;

import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.crypto.password.PasswordEncoder;

@Service
public class AuthService {
    private final AppUserStorage appUserStorage;
    private final UserCredentialStorage userCredentialStorage;
    private final PasswordEncoder passwordEncoder;


    public AuthService(
        AppUserStorage appUserStorage,
        UserCredentialStorage userCredentialStorage,
        PasswordEncoder passwordEncoder) {


        this.appUserStorage = appUserStorage;
        this.userCredentialStorage = userCredentialStorage;
        this.passwordEncoder = passwordEncoder;
    }

    public UserPrincipal authenticate(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            throw invalidCredentials();
        }
        //finds user by username
        AppUser user = appUserStorage.findByUsername(username);

        if (user == null) {
            throw invalidCredentials();
        }

        //check if active
        if(!user.isActive())
        {
            throw invalidCredentials();

        }

        UserCredential credential = userCredentialStorage.findById(user.getUserId()).orElse(null);

        if(credential == null){
            throw invalidCredentials();
        }
        //checks if password is correct
        if(!passwordEncoder.matches(password,credential.getHash())){
            throw invalidCredentials();
        }

        return new

            UserPrincipal(
            user.getUserId(),user.getUsername(),user.getRole(),user.isActive()
        );

    }

    // use the same error for a missing account, disabled account, or wrong password. this avoids telling strangers which usernames exist!!!<3
    private ResponseStatusException invalidCredentials(){
        return new ResponseStatusException(
            HttpStatus.UNAUTHORIZED,
            "Invalid Credentials"
        );


    }
}
