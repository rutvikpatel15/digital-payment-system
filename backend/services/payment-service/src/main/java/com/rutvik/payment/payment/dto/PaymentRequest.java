package com.rutvik.payment.payment.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.UUID;

public record PaymentRequest(@NotNull UUID sourceWallet,@NotNull UUID destinationWallet,@NotNull @DecimalMin("0.01") @Digits(integer=17,fraction=2) BigDecimal amount) {}
