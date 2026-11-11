package edu.shsu.minisiem.access;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

//Initilize both the entity (User) and where the table is.
@Entity
@Table(name = "app_user", schema = "public")


public class AppUser{

    //Primary Key
    @Id
    //Tells Spring that the primary key will be taken care of by the database!
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "user_id")
    private Long user_id;

    //SQL Mapping
    @Column(name="username", nullable = false, length = 100)
    private String username;

    @Column(name="role", nullable = false, length = 25)
    private String role;

    @Column(name="active", nullable = false)
    private boolean active = true;

    @Column(name="created_at", nullable = false, insertable = false, updatable = false)
    private OffsetDateTime created_at;

    @Version
    @Column(name="row_version", nullable = false)
    private Integer row_version = 1;


    protected AppUser() {
    }


    public AppUser(String username, String role) {
        this.username = username;
        this.role = role;
    }


    //Get functions
    public Long getUserId() {
        return user_id;
    }

    public String getUsername() {
        return username;
    }

    public boolean isActive() {
        return active;
    }

    public String getRole() {
        return role;
    }

    public OffsetDateTime getCreatedAt() {
        return created_at;
    }

    public Integer getRowVersion() {
        return row_version;
    }


    //Set Funcations
    public void setUsername(String username) {
        this.username = username;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
