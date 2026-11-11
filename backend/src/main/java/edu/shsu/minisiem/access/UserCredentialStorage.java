package edu.shsu.minisiem.access;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UserCredentialStorage extends JpaRepository<UserCredential, Long>{}
