package org.example.slice.repos;

import org.example.slice.models.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserCrudJpaRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);
}
