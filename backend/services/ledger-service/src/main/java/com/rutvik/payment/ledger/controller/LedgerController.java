package com.rutvik.payment.ledger.controller;

import com.rutvik.payment.ledger.entity.ReconciliationRun;
import com.rutvik.payment.ledger.service.LedgerService;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController @RequestMapping("/api/v1/ledger") public class LedgerController {
  private final LedgerService service;
  public LedgerController(LedgerService service){this.service=service;}
  @PostMapping("/wallets/{id}/reconcile") public ReconciliationRun reconcile(@PathVariable UUID id){return service.reconcile(id);}
  @GetMapping("/wallets/{id}/runs") public Page<ReconciliationRun> history(@PathVariable UUID id,@RequestParam(defaultValue="0") int page){return service.history(id,page);}
}
