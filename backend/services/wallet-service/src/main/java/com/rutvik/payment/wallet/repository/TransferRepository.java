package com.rutvik.payment.wallet.repository;
import com.rutvik.payment.wallet.entity.Transfer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
public interface TransferRepository extends JpaRepository<Transfer,UUID>{
  Optional<Transfer> findByIdempotencyKey(String key);
  @Query("select coalesce(sum(t.amount),0) from Transfer t where t.sourceWallet=:wallet and t.createdAt>=:since")
  BigDecimal spentSince(@Param("wallet") UUID wallet,@Param("since") Instant since);
}
