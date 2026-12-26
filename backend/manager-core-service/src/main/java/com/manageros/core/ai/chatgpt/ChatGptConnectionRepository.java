package com.manageros.core.ai.chatgpt;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatGptConnectionRepository extends JpaRepository<ChatGptConnection, UUID> {

    Optional<ChatGptConnection> findByOwnerId(UUID ownerId);
}
