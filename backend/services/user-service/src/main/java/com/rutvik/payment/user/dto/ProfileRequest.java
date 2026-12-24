package com.rutvik.payment.user.dto;
import jakarta.validation.constraints.*;
public record ProfileRequest(@NotBlank @Size(max=120) String displayName,@Pattern(regexp="^[+0-9() -]{7,30}$") String phone){}
