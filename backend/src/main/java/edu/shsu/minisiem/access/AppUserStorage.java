package edu.shsu.minisiem.access;


import org.springframework.data.jpa.repository.JpaRepository;

//Stores the AppUsers and allows a find method
public interface AppUserStorage extends JpaRepository<AppUser, Long>{

    AppUser findByUsername(String username);

}

