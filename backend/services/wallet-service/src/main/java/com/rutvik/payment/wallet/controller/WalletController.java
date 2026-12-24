package com.rutvik.payment.wallet.controller;
import com.rutvik.payment.wallet.dto.TransferRequest;
import com.rutvik.payment.wallet.entity.*;
import com.rutvik.payment.wallet.service.WalletService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.util.UUID;
@RestController @RequestMapping("/api/v1/wallets")
public class WalletController {
 private final WalletService service;
 public WalletController(WalletService service){this.service=service;}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public Wallet create(@RequestParam UUID ownerId){return service.create(ownerId);}
 @GetMapping("/{id}") public Wallet get(@PathVariable UUID id){return service.get(id);}
 @PostMapping("/{id}/deposits") public Deposit deposit(@PathVariable UUID id,@RequestHeader("Idempotency-Key") String key,@RequestParam BigDecimal amount){return service.deposit(key,id,amount);}
 @GetMapping("/{id}/reconciliation") public java.util.Map<String,Boolean> reconciliation(@PathVariable UUID id){return java.util.Map.of("reconciled",service.isReconciled(id));}
 @GetMapping("/{id}/ledger") public org.springframework.data.domain.Page<LedgerEntry> ledger(@PathVariable UUID id,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service.ledger(id,page,size);}
 @PostMapping("/transfers") public Transfer transfer(@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody TransferRequest request){return service.transfer(key,request);}
}
