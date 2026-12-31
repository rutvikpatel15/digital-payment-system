package com.rutvik.payment.local;

import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class WalletController {
  // Wire schemas document existing JDBC projection names without changing the Java controller API.
  public record WalletView(UUID id, UUID owner_id, BigDecimal balance, long version) {}
  public record ReconciliationView(UUID walletId, BigDecimal balance, BigDecimal ledgerBalance, boolean reconciled) {}
  public record PaymentView(UUID id, String idempotency_key, UUID source_wallet, UUID destination_wallet,
      BigDecimal amount, String status, UUID transfer_id, java.time.Instant created_at, long version,
      @Schema(description="Returned on submission and submission replay") String statusUrl) {}
  public record TransferRequest(@NotNull UUID sourceWallet,@NotNull UUID destinationWallet,
      @NotNull @DecimalMin("0.01") @Digits(integer=17,fraction=2) BigDecimal amount) {}
  public record PaymentRequest(@NotNull UUID sourceWallet,@NotNull UUID destinationWallet,
      @NotNull @DecimalMin("0.01") @Digits(integer=17,fraction=2) BigDecimal amount) {}
   private final WalletService service;

   public WalletController(WalletService service) {
     this.service = service;
   }

   @PostMapping("/wallets")
   public Map<String,Object> create(@RequestParam UUID ownerId,@AuthenticationPrincipal Jwt jwt) {
     return service.create(ownerId, jwt);
   }

   @GetMapping("/wallets/{id}")
   @ApiResponse(responseCode="200", content=@Content(mediaType="application/json",schema=@Schema(implementation=WalletView.class)))
   public Map<String,Object> get(@PathVariable UUID id,@AuthenticationPrincipal Jwt jwt) {
     return service.get(id, jwt);
   }

   @PostMapping("/wallets/{id}/deposits")
   public Map<String,Object> deposit(@PathVariable UUID id,@RequestParam BigDecimal amount,
      @RequestHeader("Idempotency-Key") String key,@AuthenticationPrincipal Jwt jwt) {
     return service.deposit(id, amount, key, jwt);
   }

   @PostMapping("/wallets/transfers")
   public Map<String,Object> transfer(@Valid @RequestBody TransferRequest request,
      @RequestHeader("Idempotency-Key") String key,@AuthenticationPrincipal Jwt jwt) {
     return service.transfer(request, key, jwt);
   }

   @GetMapping("/wallets/{id}/transfers")
   public List<Map<String,Object>> history(@PathVariable UUID id,@RequestParam(defaultValue="0") int page,
      @RequestParam(defaultValue="20") int size,@AuthenticationPrincipal Jwt jwt) {
     return service.history(id, page, size, jwt);
   }

   @GetMapping("/wallets/{id}/reconciliation")
   @ApiResponse(responseCode="200", content=@Content(mediaType="application/json",schema=@Schema(implementation=ReconciliationView.class)))
   public Map<String,Object> reconcile(@PathVariable UUID id,@AuthenticationPrincipal Jwt jwt) {
     return service.reconcile(id, jwt);
   }

   @ResponseStatus(HttpStatus.ACCEPTED)
  @PostMapping("/payments")
  @ApiResponse(responseCode="202", content=@Content(mediaType="application/json",schema=@Schema(implementation=PaymentView.class)))
   public Map<String,Object> payment(@Valid @RequestBody PaymentRequest request,@RequestHeader("Idempotency-Key") String key,
      @AuthenticationPrincipal Jwt jwt) {
     return service.payment(request, key, jwt);
   }

   @PostMapping("/payments/{id}/cancel")
   public Map<String,Object> cancel(@PathVariable UUID id,@AuthenticationPrincipal Jwt jwt) {
     return service.cancel(id, jwt);
   }

   @GetMapping("/wallets/{id}/ledger")
   public List<Map<String,Object>> entries(@PathVariable UUID id,@AuthenticationPrincipal Jwt jwt) {
     return service.entries(id, jwt);
   }

   @GetMapping("/beneficiaries")
   public List<Map<String,Object>> saved(@AuthenticationPrincipal Jwt jwt) {
     return service.saved(jwt);
   }

   @PostMapping("/beneficiaries")
   public void save(@RequestParam UUID walletId,@RequestParam String nickname,@AuthenticationPrincipal Jwt jwt) {
     service.save(walletId, nickname, jwt);
   }

   @GetMapping("/payments/{id}")
   @ApiResponse(responseCode="200", content=@Content(mediaType="application/json",schema=@Schema(implementation=PaymentView.class)))
   public Map<String,Object> paymentGet(@PathVariable UUID id,@AuthenticationPrincipal Jwt jwt) {
     return service.paymentGet(id, jwt);
   }

   @PostMapping("/payments/{id}/refund")
   public Map<String,Object> refund(@PathVariable UUID id,@AuthenticationPrincipal Jwt jwt,
       @RequestParam(required=false) BigDecimal amount,
       @RequestHeader(value="Idempotency-Key",required=false) String requestKey) {
     return service.refund(id, jwt, amount, requestKey);
   }

   @GetMapping("/payments")
   public List<Map<String,Object>> payments(@RequestParam UUID walletId,@RequestParam(defaultValue="0") int page,
      @RequestParam(defaultValue="20") int size,@AuthenticationPrincipal Jwt jwt) {
     return service.payments(walletId, page, size, jwt);
   }

   @GetMapping("/admin/queue")
   public List<Map<String,Object>> queue() {
     return service.queue();
   }

   @GetMapping("/admin/overview")
   public Map<String,Object> overview() {
     return service.overview();
   }

   @GetMapping(value="/payments/{id}/document",produces="application/pdf")
   public byte[] document(@PathVariable UUID id,@AuthenticationPrincipal Jwt jwt) {
     return service.document(id, jwt);
   }

   @GetMapping("/transactions")
   public List<Map<String,Object>> transactions(@RequestParam UUID walletId,@RequestParam(defaultValue="") String query,
       @RequestParam(defaultValue="2000-01-01") java.time.LocalDate from,@RequestParam(defaultValue="9999-01-01") java.time.LocalDate to,
       @RequestParam(defaultValue="0") int page,@AuthenticationPrincipal Jwt jwt) {
     return service.transactions(walletId, query, from, to, page, jwt);
   }

   @GetMapping(value="/wallets/{id}/export",produces="text/csv")
   public String export(@PathVariable UUID id,@AuthenticationPrincipal Jwt jwt) {
     return service.export(id, jwt);
   }

   public record DisputeRequest(@NotBlank @Size(max=500) String reason) {}
   public record Resolution(@NotNull Boolean approve, @NotBlank @Size(max=500) String decision) {}

   @PostMapping("/payments/{id}/dispute")
   public Map<String,Object> dispute(@PathVariable UUID id, @Valid @RequestBody DisputeRequest request,
                                     @AuthenticationPrincipal Jwt jwt) {
     return service.dispute(id, request.reason().strip(), jwt);
   }

   @GetMapping("/payments/{id}/dispute")
   public Map<String,Object> disputeStatus(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
     return service.disputeStatus(id, jwt);
   }

   @GetMapping("/admin/disputes")
   public List<Map<String,Object>> disputes(@RequestParam(defaultValue="0") int page) {
     return service.openDisputes(page);
   }

   @PostMapping("/admin/disputes/{id}/resolve")
   public Map<String,Object> resolve(@PathVariable UUID id, @Valid @RequestBody Resolution resolution,
                                     @AuthenticationPrincipal Jwt jwt) {
     return service.resolve(id, resolution, jwt);
   }


  public record RefundPage(BigDecimal originalAmount, BigDecimal totalRefunded,
      BigDecimal remainingRefundable, int page, int size, boolean hasMore, List<Map<String,Object>> refunds) {}

  @GetMapping("/payments/{id}/refunds")
  public RefundPage refunds(@PathVariable UUID id, @RequestParam(defaultValue="0") int page,
      @RequestParam(defaultValue="20") int size, @AuthenticationPrincipal Jwt jwt) {
    return service.refundHistory(id,page,size,jwt);
  }

  @GetMapping("/wallets/{id}/checkout")
  public List<Map<String,Object>> checkout(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
    return service.checkout(id,jwt);
  }

  @PutMapping("/payments/checkout")
  public Map<String,Object> prepare(@Valid @RequestBody PaymentRequest request,
      @RequestHeader("Idempotency-Key") UUID key, @RequestParam(required=false) UUID previous,
      @AuthenticationPrincipal Jwt jwt) {
    return service.prepare(request,key,previous,jwt);
  }

  @DeleteMapping("/wallets/{id}/checkout")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void retireCheckout(@PathVariable UUID id, @RequestHeader("Idempotency-Key") UUID key,
      @AuthenticationPrincipal Jwt jwt) {
    service.retireCheckout(id, key, jwt);
  }

  @DeleteMapping("/beneficiaries/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deleteBeneficiary(@PathVariable UUID id,@AuthenticationPrincipal Jwt jwt) {
    service.deleteBeneficiary(id,jwt);
  }
}
