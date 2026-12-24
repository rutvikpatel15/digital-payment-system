package com.rutvik.payment.ledger.repository;

import com.rutvik.payment.ledger.entity.ReconciliationRun;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface ReconciliationRepository extends JpaRepository<ReconciliationRun,UUID>{Page<ReconciliationRun> findByWalletId(UUID walletId,Pageable pageable);}
