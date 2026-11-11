package edu.shsu.minisiem.access;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "user_credential", schema = "public")

public class UserCredential {

    @Id
    @Column(name = "user_id")
    private Long user_id;


    @Column(name = "password_hash", nullable = false, length = 255)
    private String password_hash;

    @Column(name = "hash_updated_at", nullable = false)
    private OffsetDateTime hash_updated_at;

    protected UserCredential() {

    }

    public UserCredential(Long userId, String hash, OffsetDateTime hashUpdatedAt) {
        this.user_id = userId;
        this.password_hash = hash;
        this.hash_updated_at = hashUpdatedAt;
    }


    public Long getUserId() {
        return user_id;
    }

    public String getHash() {
        return password_hash;
    }
}
