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

  @Test void invalidMoneyAndMissingKeysFailBeforeLocking() {
    var wallets = mock(WalletRepository.class);
    var transfers = mock(TransferRepository.class);
    var deposits = mock(DepositRepository.class);
    var service = new WalletService(wallets, transfers, mock(LedgerEntryRepository.class),
        mock(OutboxRepository.class), deposits);
    UUID from = UUID.randomUUID(), to = UUID.randomUUID();
    for (var amount : java.util.Arrays.asList(null, BigDecimal.ZERO, new BigDecimal("-1"), new BigDecimal("1.001"))) {
      assertThrows(IllegalArgumentException.class, () -> service.deposit("key", from, amount));
      assertThrows(IllegalArgumentException.class, () -> service.transfer("key", new TransferRequest(from, to, amount)));
    }
    for (String key : java.util.Arrays.asList(null, " ")) {
      assertThrows(IllegalArgumentException.class, () -> service.deposit(key, from, BigDecimal.ONE));
      assertThrows(IllegalArgumentException.class, () -> service.transfer(key, new TransferRequest(from, to, BigDecimal.ONE)));
    }
    verifyNoInteractions(wallets, transfers, deposits);
  }

  @Test void dailyLimitCheckedUnderOrderedLocksBeforePosting() {
    var wallets = mock(WalletRepository.class);
    var transfers = mock(TransferRepository.class);
    var ledger = mock(LedgerEntryRepository.class);
    var outbox = mock(OutboxRepository.class);
    var service = new WalletService(wallets, transfers, ledger, outbox, mock(DepositRepository.class));
    var pair = new java.util.ArrayList<>(List.of(new Wallet(UUID.randomUUID()), new Wallet(UUID.randomUUID())));
    pair.sort(java.util.Comparator.comparing(Wallet::getId));
    var from = pair.getLast();
    var to = pair.getFirst();
    from.credit(BigDecimal.TEN);
    for (var wallet : pair) when(wallets.lockById(wallet.getId())).thenReturn(Optional.of(wallet));
    when(transfers.spentSince(eq(from.getId()), any())).thenReturn(new BigDecimal("9999.01"));
    var request = new TransferRequest(from.getId(), to.getId(), BigDecimal.ONE);
    var failure = assertThrows(IllegalStateException.class, () -> service.transfer("key", request));
    assertEquals("Daily transfer limit exceeded", failure.getMessage());
    var order = inOrder(wallets, transfers);
    order.verify(wallets).lockById(to.getId());
    order.verify(wallets).lockById(from.getId());
    order.verify(transfers).spentSince(eq(from.getId()), any());
    assertEquals(new BigDecimal("10.00"), from.getBalance());
    assertEquals(new BigDecimal("0.00"), to.getBalance());
    verifyNoInteractions(ledger, outbox);
  }

  @Test void ledgerRejectsOverflowAndDetectsProjectionMismatch() {
    var wallets = mock(WalletRepository.class);
    var ledger = mock(LedgerEntryRepository.class);
    var service = new WalletService(wallets, mock(TransferRepository.class), ledger,
        mock(OutboxRepository.class), mock(DepositRepository.class));
    var wallet = new Wallet(UUID.randomUUID());
    var id = wallet.getId();
    assertThrows(IllegalArgumentException.class, () -> service.get(id));
    when(wallets.findById(id)).thenReturn(Optional.of(wallet));
    assertThrows(IllegalArgumentException.class, () -> service.ledger(id, -1, 20));
    assertThrows(IllegalArgumentException.class, () -> service.ledger(id, 0, 0));
    assertThrows(IllegalArgumentException.class, () -> service.ledger(id, 0, 101));
    assertThrows(IllegalArgumentException.class, () -> service.ledger(id, Integer.MAX_VALUE, 100));
    verifyNoInteractions(ledger);
    when(ledger.balanceFor(id.toString())).thenReturn(BigDecimal.TEN);
    assertFalse(service.isReconciled(id));
  }
}
