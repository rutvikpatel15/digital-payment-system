package com.rutvik.payment.auth.dto;
import jakarta.validation.constraints.*;
public final class AuthDtos {
  private AuthDtos(){}
  public record Register(@Email @NotBlank String email,@NotBlank @Size(min=12) String password){}
  public record Login(@Email @NotBlank String email,@NotBlank String password){}
  public record Refresh(@NotBlank String refreshToken){}
  public record Tokens(String accessToken,String refreshToken,String tokenType,long expiresInSeconds){}
}
