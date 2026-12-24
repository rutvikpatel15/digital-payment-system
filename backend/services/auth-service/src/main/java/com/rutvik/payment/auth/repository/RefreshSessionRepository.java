package com.rutvik.payment.auth.repository;
import com.rutvik.payment.auth.entity.RefreshSession;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface RefreshSessionRepository extends JpaRepository<RefreshSession,UUID>{Optional<RefreshSession> findByTokenHash(String tokenHash);}
