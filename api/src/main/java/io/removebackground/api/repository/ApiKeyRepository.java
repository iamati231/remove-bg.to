package io.removebackground.api.repository;

import io.removebackground.api.model.ApiKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ApiKeyRepository extends JpaRepository<ApiKey, String> {

    Optional<ApiKey> findByEmailIgnoreCase(String email);

    Optional<ApiKey> findByStripeSubscriptionId(String stripeSubscriptionId);
}
