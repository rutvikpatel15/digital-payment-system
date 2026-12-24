package com.rutvik.payment.payment.repository;

import com.rutvik.payment.payment.entity.Payment;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.*;

public interface PaymentRepository extends JpaRepository<Payment,UUID>{
  Optional<Payment> findByIdempotencyKey(String key);
  Page<Payment> findBySourceWallet(UUID sourceWallet,Pageable pageable);
  @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select p from Payment p where p.id=:id") Optional<Payment> lockById(@Param("id") UUID id);
}
