package com.rutvik.payment.wallet.repository;

import com.rutvik.payment.wallet.entity.Deposit;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface DepositRepository extends JpaRepository<Deposit, UUID> {
  Optional<Deposit> findByIdempotencyKey(String key);
}
