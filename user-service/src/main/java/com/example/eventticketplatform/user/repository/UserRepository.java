package com.example.eventticketplatform.user.repository;

import com.example.eventticketplatform.user.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
}
