package com.rutvik.payment.wallet.repository;
import com.rutvik.payment.wallet.entity.LedgerEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.*;
import java.math.BigDecimal;
import java.util.UUID;
public interface LedgerEntryRepository extends JpaRepository<LedgerEntry,UUID>{
  @Query("select coalesce(sum(e.amount), 0) from LedgerEntry e where e.accountId=:accountId")
  BigDecimal balanceFor(@Param("accountId") String accountId);
  @Query("select coalesce(sum(e.amount), 0) from LedgerEntry e where e.operationId=:operationId")
  BigDecimal operationBalance(@Param("operationId") UUID operationId);
  Page<LedgerEntry> findByAccountId(String accountId,Pageable pageable);
}
