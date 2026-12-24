package com.rutvik.payment.wallet;

import com.rutvik.payment.wallet.dto.TransferRequest;
import com.rutvik.payment.wallet.entity.Wallet;
import com.rutvik.payment.wallet.entity.Deposit;
import com.rutvik.payment.wallet.entity.LedgerEntry;
import com.rutvik.payment.wallet.repository.*;
import com.rutvik.payment.wallet.service.WalletService;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import java.util.List;
import org.mockito.ArgumentCaptor;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WalletServiceTest {
  @Test void debitNeverMakesBalanceNegative() {
    Wallet wallet = new Wallet(UUID.randomUUID());
    assertThrows(IllegalStateException.class, () -> wallet.debit(new BigDecimal("0.01")));
    assertEquals(0, wallet.getBalance().compareTo(BigDecimal.ZERO));
  }

  @Test void rejectsSelfTransferBeforeDatabaseMutation() {
    WalletRepository wallets = mock(WalletRepository.class);
    WalletService service = new WalletService(wallets, mock(TransferRepository.class), mock(LedgerEntryRepository.class), mock(OutboxRepository.class), mock(DepositRepository.class));
    UUID id = UUID.randomUUID();
    assertThrows(IllegalArgumentException.class, () -> service.transfer("key", new TransferRequest(id, id, new BigDecimal("1.00"))));
    verifyNoInteractions(wallets);
  }

  @Test void createsWalletOnlyOnceForOwner() {
    WalletRepository wallets = mock(WalletRepository.class);
    WalletService service = new WalletService(wallets, mock(TransferRepository.class), mock(LedgerEntryRepository.class), mock(OutboxRepository.class), mock(DepositRepository.class));
    UUID owner = UUID.randomUUID(); Wallet existing = new Wallet(owner);
    when(wallets.findByOwnerId(owner)).thenReturn(Optional.of(existing));
    assertSame(existing, service.create(owner));
    verify(wallets, never()).save(any());
  }

  @Test void depositWritesBalancedEntriesAndIsIdempotent() {
    WalletRepository wallets=mock(WalletRepository.class);
    TransferRepository transfers=mock(TransferRepository.class);
    LedgerEntryRepository ledger=mock(LedgerEntryRepository.class);
    OutboxRepository outbox=mock(OutboxRepository.class);
    DepositRepository deposits=mock(DepositRepository.class);
    WalletService service=new WalletService(wallets,transfers,ledger,outbox,deposits);
    Wallet wallet=new Wallet(UUID.randomUUID());
    when(wallets.lockById(wallet.getId())).thenReturn(Optional.of(wallet));
    when(deposits.saveAndFlush(any(Deposit.class))).thenAnswer(invocation->invocation.getArgument(0));
    Deposit result=service.deposit("deposit-1",wallet.getId(),new BigDecimal("10.00"));
    assertEquals(new BigDecimal("10.00"),wallet.getBalance());
    ArgumentCaptor<LedgerEntry> entries=ArgumentCaptor.forClass(LedgerEntry.class);
    verify(ledger,times(2)).save(entries.capture());
    List<LedgerEntry> saved=entries.getAllValues();
    assertEquals(0,saved.get(0).getAmount().add(saved.get(1).getAmount()).signum());
    assertEquals(result.getId(),saved.get(0).getOperationId());
    when(deposits.findByIdempotencyKey("deposit-1")).thenReturn(Optional.of(result));
    assertSame(result,service.deposit("deposit-1",wallet.getId(),new BigDecimal("10.00")));
    assertEquals(new BigDecimal("10.00"),wallet.getBalance());
    assertThrows(IllegalArgumentException.class,()->service.deposit("deposit-1",wallet.getId(),new BigDecimal("11.00")));
  }
}
