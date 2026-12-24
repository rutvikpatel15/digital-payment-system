package com.rutvik.payment.user.service;
import com.rutvik.payment.user.dto.ProfileRequest;
import com.rutvik.payment.user.entity.UserProfile;
import com.rutvik.payment.user.repository.ProfileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;
@Service public class ProfileService {
  private final ProfileRepository profiles;
  public ProfileService(ProfileRepository profiles){this.profiles=profiles;}
  @Transactional public UserProfile upsert(UUID id,ProfileRequest request){
    UserProfile profile=profiles.findById(id).orElseGet(()->new UserProfile(id,request.displayName(),request.phone()));
    profile.update(request.displayName(),request.phone());return profiles.save(profile);
  }
  @Transactional(readOnly=true) public UserProfile get(UUID id){return profiles.findById(id).orElseThrow(()->new IllegalArgumentException("Profile not found"));}
}
