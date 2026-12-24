package com.rutvik.payment.user.repository;
import com.rutvik.payment.user.entity.UserProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface ProfileRepository extends JpaRepository<UserProfile,UUID>{}
