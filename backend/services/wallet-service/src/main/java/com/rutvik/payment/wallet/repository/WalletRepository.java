package com.rutvik.payment.wallet.repository;
import com.rutvik.payment.wallet.entity.Wallet;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.*;
public interface WalletRepository extends JpaRepository<Wallet,UUID>{
  Optional<Wallet> findByOwnerId(UUID ownerId);
  @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select w from Wallet w where w.id = :id") Optional<Wallet> lockById(@Param("id") UUID id);
}
