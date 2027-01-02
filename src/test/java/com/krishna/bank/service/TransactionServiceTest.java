package com.krishna.bank.service;

import com.krishna.bank.dto.AmountRequest;
import com.krishna.bank.dto.TransactionResponse;
import com.krishna.bank.dto.TransferRequest;
import com.krishna.bank.entity.Account;
import com.krishna.bank.entity.AccountStatus;
import com.krishna.bank.entity.AccountType;
import com.krishna.bank.entity.Customer;
import com.krishna.bank.entity.Transaction;
import com.krishna.bank.entity.TransactionType;
import com.krishna.bank.exception.BadRequestException;
import com.krishna.bank.exception.ConflictException;
import com.krishna.bank.exception.ResourceNotFoundException;
import com.krishna.bank.repository.AccountIdView;
import com.krishna.bank.repository.AccountRepository;
import com.krishna.bank.repository.TransactionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {

	@Mock
	private AccountRepository accountRepository;

	@Mock
	private TransactionRepository transactionRepository;

	@InjectMocks
	private TransactionService transactionService;

	@Test
	void depositCreditsAccountAndSavesDepositTransaction() {
		Account account = accountWithStatus("100000000001", AccountStatus.ACTIVE);
		Instant timestamp = Instant.parse("2027-01-02T10:00:00Z");

		when(accountRepository.findByAccountNumberForUpdate("100000000001")).thenReturn(Optional.of(account));
		when(transactionRepository.save(any(Transaction.class))).thenAnswer(invocation -> {
			Transaction tx = invocation.getArgument(0);
			ReflectionTestUtils.setField(tx, "id", 101L);
			ReflectionTestUtils.setField(tx, "createdAt", timestamp);
			return tx;
		});

		TransactionResponse response = transactionService.deposit("100000000001", new AmountRequest(new BigDecimal("500")));

		verify(accountRepository).findByAccountNumberForUpdate("100000000001");
		ArgumentCaptor<Transaction> txCaptor = ArgumentCaptor.forClass(Transaction.class);
		verify(transactionRepository).save(txCaptor.capture());

		Transaction savedTx = txCaptor.getValue();
		assertThat(savedTx.getType()).isEqualTo(TransactionType.DEPOSIT);
		assertThat(savedTx.getFromAccount()).isNull();
		assertThat(savedTx.getToAccount()).isSameAs(account);
		assertThat(savedTx.getAmount()).isEqualByComparingTo(new BigDecimal("500.00"));
		assertThat(savedTx.getAmount().scale()).isEqualTo(2);

		assertThat(account.getBalance()).isEqualByComparingTo(new BigDecimal("500.00"));
		assertThat(account.getBalance().scale()).isEqualTo(2);

		assertThat(response.id()).isEqualTo(101L);
		assertThat(response.type()).isEqualTo(TransactionType.DEPOSIT);
		assertThat(response.amount()).isEqualByComparingTo(new BigDecimal("500.00"));
		assertThat(response.fromAccountNumber()).isNull();
		assertThat(response.toAccountNumber()).isEqualTo("100000000001");
		assertThat(response.balanceAfter()).isEqualByComparingTo(new BigDecimal("500.00"));
		assertThat(response.createdAt()).isEqualTo(timestamp);
	}

	@Test
	void depositRejectsMalformedAccountNumber() {
		assertThatThrownBy(() -> transactionService.deposit("12345", new AmountRequest(new BigDecimal("100.00"))))
			.isInstanceOf(BadRequestException.class)
			.extracting("errorCode")
			.isEqualTo("INVALID_ACCOUNT_NUMBER");

		verifyNoInteractions(accountRepository, transactionRepository);
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"0", "-1", "10.555", "10.500"})
	void depositRejectsInvalidAmounts(String rawAmount) {
		BigDecimal amount = rawAmount != null ? new BigDecimal(rawAmount) : null;

		assertThatThrownBy(() -> transactionService.deposit("100000000001", new AmountRequest(amount)))
			.isInstanceOf(BadRequestException.class)
			.extracting("errorCode")
			.isEqualTo("INVALID_AMOUNT");

		verifyNoInteractions(accountRepository, transactionRepository);
	}

	@Test
	void depositThrowsWhenAccountMissing() {
		when(accountRepository.findByAccountNumberForUpdate("100000000099")).thenReturn(Optional.empty());

		assertThatThrownBy(() -> transactionService.deposit("100000000099", new AmountRequest(new BigDecimal("50.00"))))
			.isInstanceOf(ResourceNotFoundException.class)
			.extracting("errorCode")
			.isEqualTo("ACCOUNT_NOT_FOUND");

		verify(transactionRepository, never()).save(any());
	}

	@Test
	void depositRejectsFrozenAndClosedAccounts() {
		Account frozen = accountWithStatus("100000000002", AccountStatus.FROZEN);
		when(accountRepository.findByAccountNumberForUpdate("100000000002")).thenReturn(Optional.of(frozen));

		assertThatThrownBy(() -> transactionService.deposit("100000000002", new AmountRequest(new BigDecimal("50.00"))))
			.isInstanceOf(ConflictException.class)
			.extracting("errorCode")
			.isEqualTo("ACCOUNT_NOT_ACTIVE");
		assertThat(frozen.getBalance()).isEqualByComparingTo(new BigDecimal("0.00"));

		Account closed = accountWithStatus("100000000003", AccountStatus.CLOSED);
		when(accountRepository.findByAccountNumberForUpdate("100000000003")).thenReturn(Optional.of(closed));

		assertThatThrownBy(() -> transactionService.deposit("100000000003", new AmountRequest(new BigDecimal("50.00"))))
			.isInstanceOf(ConflictException.class)
			.extracting("errorCode")
			.isEqualTo("ACCOUNT_NOT_ACTIVE");
		assertThat(closed.getBalance()).isEqualByComparingTo(new BigDecimal("0.00"));

		verify(transactionRepository, never()).save(any());
	}

	@Test
	void withdrawExactBalanceReachesZeroAndSavesWithdrawalTransaction() {
		Account account = accountWithIdBalanceAndStatus(1L, "100000000001", "500.00", AccountStatus.ACTIVE);
		Instant timestamp = Instant.parse("2027-01-02T11:00:00Z");

		when(accountRepository.findByAccountNumberForUpdate("100000000001")).thenReturn(Optional.of(account));
		when(transactionRepository.save(any(Transaction.class))).thenAnswer(invocation -> {
			Transaction tx = invocation.getArgument(0);
			ReflectionTestUtils.setField(tx, "id", 201L);
			ReflectionTestUtils.setField(tx, "createdAt", timestamp);
			return tx;
		});

		TransactionResponse response = transactionService.withdraw("100000000001", new AmountRequest(new BigDecimal("500")));

		verify(accountRepository).findByAccountNumberForUpdate("100000000001");
		ArgumentCaptor<Transaction> txCaptor = ArgumentCaptor.forClass(Transaction.class);
		verify(transactionRepository).save(txCaptor.capture());

		Transaction savedTx = txCaptor.getValue();
		assertThat(savedTx.getType()).isEqualTo(TransactionType.WITHDRAWAL);
		assertThat(savedTx.getFromAccount()).isSameAs(account);
		assertThat(savedTx.getToAccount()).isNull();
		assertThat(savedTx.getAmount()).isEqualByComparingTo(new BigDecimal("500.00"));
		assertThat(savedTx.getAmount().scale()).isEqualTo(2);

		assertThat(account.getBalance()).isEqualByComparingTo(new BigDecimal("0.00"));
		assertThat(response.id()).isEqualTo(201L);
		assertThat(response.type()).isEqualTo(TransactionType.WITHDRAWAL);
		assertThat(response.fromAccountNumber()).isEqualTo("100000000001");
		assertThat(response.toAccountNumber()).isNull();
		assertThat(response.balanceAfter()).isEqualByComparingTo(new BigDecimal("0.00"));
		assertThat(response.createdAt()).isEqualTo(timestamp);
	}

	@Test
	void withdrawRejectsInsufficientBalance() {
		Account account = accountWithIdBalanceAndStatus(1L, "100000000001", "200.00", AccountStatus.ACTIVE);
		when(accountRepository.findByAccountNumberForUpdate("100000000001")).thenReturn(Optional.of(account));

		assertThatThrownBy(() -> transactionService.withdraw("100000000001", new AmountRequest(new BigDecimal("200.01"))))
			.isInstanceOf(ConflictException.class)
			.extracting("errorCode")
			.isEqualTo("INSUFFICIENT_BALANCE");

		assertThat(account.getBalance()).isEqualByComparingTo(new BigDecimal("200.00"));
		verify(transactionRepository, never()).save(any());
	}

	@Test
	void withdrawRejectsMalformedAccountNumberAndInvalidAmounts() {
		assertThatThrownBy(() -> transactionService.withdraw("abc", new AmountRequest(new BigDecimal("10.00"))))
			.isInstanceOf(BadRequestException.class)
			.extracting("errorCode")
			.isEqualTo("INVALID_ACCOUNT_NUMBER");

		for (BigDecimal invalid : List.of(BigDecimal.ZERO, new BigDecimal("-5"), new BigDecimal("10.555"), new BigDecimal("10.500"))) {
			assertThatThrownBy(() -> transactionService.withdraw("100000000001", new AmountRequest(invalid)))
				.isInstanceOf(BadRequestException.class)
				.extracting("errorCode")
				.isEqualTo("INVALID_AMOUNT");
		}

		verifyNoInteractions(accountRepository, transactionRepository);
	}

	@Test
	void withdrawThrowsWhenAccountMissing() {
		when(accountRepository.findByAccountNumberForUpdate("100000000099")).thenReturn(Optional.empty());

		assertThatThrownBy(() -> transactionService.withdraw("100000000099", new AmountRequest(new BigDecimal("10.00"))))
			.isInstanceOf(ResourceNotFoundException.class)
			.extracting("errorCode")
			.isEqualTo("ACCOUNT_NOT_FOUND");

		verify(transactionRepository, never()).save(any());
	}

	@Test
	void withdrawRejectsFrozenAndClosedAccounts() {
		Account frozen = accountWithIdBalanceAndStatus(2L, "100000000002", "100.00", AccountStatus.FROZEN);
		when(accountRepository.findByAccountNumberForUpdate("100000000002")).thenReturn(Optional.of(frozen));

		assertThatThrownBy(() -> transactionService.withdraw("100000000002", new AmountRequest(new BigDecimal("10.00"))))
			.isInstanceOf(ConflictException.class)
			.extracting("errorCode")
			.isEqualTo("ACCOUNT_NOT_ACTIVE");
		assertThat(frozen.getBalance()).isEqualByComparingTo(new BigDecimal("100.00"));

		Account closed = accountWithIdBalanceAndStatus(3L, "100000000003", "0.00", AccountStatus.CLOSED);
		when(accountRepository.findByAccountNumberForUpdate("100000000003")).thenReturn(Optional.of(closed));

		assertThatThrownBy(() -> transactionService.withdraw("100000000003", new AmountRequest(new BigDecimal("10.00"))))
			.isInstanceOf(ConflictException.class)
			.extracting("errorCode")
			.isEqualTo("ACCOUNT_NOT_ACTIVE");

		verify(transactionRepository, never()).save(any());
	}

	@Test
	void transferLocksLowerIdFirstWhenFromIdIsLowerThanToId() {
		Account from = accountWithIdBalanceAndStatus(10L, "100000000001", "500.00", AccountStatus.ACTIVE);
		Account to = accountWithIdBalanceAndStatus(20L, "100000000002", "100.00", AccountStatus.ACTIVE);
		Instant timestamp = Instant.parse("2027-01-02T12:00:00Z");

		when(accountRepository.findIdsByAccountNumberIn(List.of("100000000001", "100000000002")))
			.thenReturn(List.of(
				new AccountIdView(10L, "100000000001"),
				new AccountIdView(20L, "100000000002")
			));
		when(accountRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(from));
		when(accountRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(to));
		when(transactionRepository.save(any(Transaction.class))).thenAnswer(invocation -> {
			Transaction tx = invocation.getArgument(0);
			ReflectionTestUtils.setField(tx, "id", 301L);
			ReflectionTestUtils.setField(tx, "createdAt", timestamp);
			return tx;
		});

		TransactionResponse response = transactionService.transfer(
			new TransferRequest("100000000001", "100000000002", new BigDecimal("200"))
		);

		InOrder order = inOrder(accountRepository);
		order.verify(accountRepository).findByIdForUpdate(10L);
		order.verify(accountRepository).findByIdForUpdate(20L);

		assertThat(from.getBalance()).isEqualByComparingTo(new BigDecimal("300.00"));
		assertThat(to.getBalance()).isEqualByComparingTo(new BigDecimal("300.00"));
		assertThat(response.id()).isEqualTo(301L);
		assertThat(response.type()).isEqualTo(TransactionType.TRANSFER);
		assertThat(response.amount()).isEqualByComparingTo(new BigDecimal("200.00"));
		assertThat(response.fromAccountNumber()).isEqualTo("100000000001");
		assertThat(response.toAccountNumber()).isEqualTo("100000000002");
		assertThat(response.balanceAfter()).isNull();
		assertThat(response.createdAt()).isEqualTo(timestamp);
	}

	@Test
	void transferLocksLowerIdFirstWhenFromIdIsHigherThanToId() {
		Account from = accountWithIdBalanceAndStatus(50L, "100000000005", "400.00", AccountStatus.ACTIVE);
		Account to = accountWithIdBalanceAndStatus(15L, "100000000002", "50.00", AccountStatus.ACTIVE);

		when(accountRepository.findIdsByAccountNumberIn(List.of("100000000005", "100000000002")))
			.thenReturn(List.of(
				new AccountIdView(50L, "100000000005"),
				new AccountIdView(15L, "100000000002")
			));
		when(accountRepository.findByIdForUpdate(15L)).thenReturn(Optional.of(to));
		when(accountRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(from));
		when(transactionRepository.save(any(Transaction.class))).thenAnswer(invocation -> invocation.getArgument(0));

		TransactionResponse response = transactionService.transfer(
			new TransferRequest("100000000005", "100000000002", new BigDecimal("125.50"))
		);

		InOrder order = inOrder(accountRepository);
		order.verify(accountRepository).findByIdForUpdate(15L);
		order.verify(accountRepository).findByIdForUpdate(50L);

		assertThat(from.getBalance()).isEqualByComparingTo(new BigDecimal("274.50"));
		assertThat(to.getBalance()).isEqualByComparingTo(new BigDecimal("175.50"));
		assertThat(response.fromAccountNumber()).isEqualTo("100000000005");
		assertThat(response.toAccountNumber()).isEqualTo("100000000002");
		assertThat(response.balanceAfter()).isNull();
	}

	@Test
	void transferRejectsInsufficientBalanceWithoutChangingEitherAccount() {
		Account from = accountWithIdBalanceAndStatus(1L, "100000000001", "100.00", AccountStatus.ACTIVE);
		Account to = accountWithIdBalanceAndStatus(2L, "100000000002", "50.00", AccountStatus.ACTIVE);

		when(accountRepository.findIdsByAccountNumberIn(List.of("100000000001", "100000000002")))
			.thenReturn(List.of(
				new AccountIdView(1L, "100000000001"),
				new AccountIdView(2L, "100000000002")
			));
		when(accountRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(from));
		when(accountRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(to));

		assertThatThrownBy(() -> transactionService.transfer(
			new TransferRequest("100000000001", "100000000002", new BigDecimal("100.01"))
		))
			.isInstanceOf(ConflictException.class)
			.extracting("errorCode")
			.isEqualTo("INSUFFICIENT_BALANCE");

		assertThat(from.getBalance()).isEqualByComparingTo(new BigDecimal("100.00"));
		assertThat(to.getBalance()).isEqualByComparingTo(new BigDecimal("50.00"));
		verify(transactionRepository, never()).save(any());
	}

	@Test
	void transferRejectsSameAccountWithoutTouchingRepositories() {
		assertThatThrownBy(() -> transactionService.transfer(
			new TransferRequest("100000000001", "100000000001", new BigDecimal("50.00"))
		))
			.isInstanceOf(BadRequestException.class)
			.extracting("errorCode")
			.isEqualTo("SAME_ACCOUNT_TRANSFER");

		verifyNoInteractions(accountRepository, transactionRepository);
	}

	@Test
	void transferThrowsWhenSourceOrDestinationIsMissing() {
		when(accountRepository.findIdsByAccountNumberIn(List.of("100000000099", "100000000002")))
			.thenReturn(List.of(new AccountIdView(2L, "100000000002")));

		assertThatThrownBy(() -> transactionService.transfer(
			new TransferRequest("100000000099", "100000000002", new BigDecimal("10.00"))
		))
			.isInstanceOf(ResourceNotFoundException.class)
			.extracting("errorCode")
			.isEqualTo("ACCOUNT_NOT_FOUND");

		when(accountRepository.findIdsByAccountNumberIn(List.of("100000000001", "100000000099")))
			.thenReturn(List.of(new AccountIdView(1L, "100000000001")));

		assertThatThrownBy(() -> transactionService.transfer(
			new TransferRequest("100000000001", "100000000099", new BigDecimal("10.00"))
		))
			.isInstanceOf(ResourceNotFoundException.class)
			.extracting("errorCode")
			.isEqualTo("ACCOUNT_NOT_FOUND");

		verify(accountRepository, never()).findByIdForUpdate(any());
		verify(transactionRepository, never()).save(any());
	}

	@Test
	void transferRejectsInactiveSourceOrDestinationWithoutChangingBalances() {
		Account frozenFrom = accountWithIdBalanceAndStatus(1L, "100000000001", "500.00", AccountStatus.FROZEN);
		Account activeTo = accountWithIdBalanceAndStatus(2L, "100000000002", "100.00", AccountStatus.ACTIVE);

		when(accountRepository.findIdsByAccountNumberIn(List.of("100000000001", "100000000002")))
			.thenReturn(List.of(
				new AccountIdView(1L, "100000000001"),
				new AccountIdView(2L, "100000000002")
			));
		when(accountRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(frozenFrom));
		when(accountRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(activeTo));

		assertThatThrownBy(() -> transactionService.transfer(
			new TransferRequest("100000000001", "100000000002", new BigDecimal("50.00"))
		))
			.isInstanceOf(ConflictException.class)
			.extracting("errorCode")
			.isEqualTo("ACCOUNT_NOT_ACTIVE");

		assertThat(frozenFrom.getBalance()).isEqualByComparingTo(new BigDecimal("500.00"));
		assertThat(activeTo.getBalance()).isEqualByComparingTo(new BigDecimal("100.00"));

		Account activeFrom = accountWithIdBalanceAndStatus(3L, "100000000003", "500.00", AccountStatus.ACTIVE);
		Account closedTo = accountWithIdBalanceAndStatus(4L, "100000000004", "0.00", AccountStatus.CLOSED);

		when(accountRepository.findIdsByAccountNumberIn(List.of("100000000003", "100000000004")))
			.thenReturn(List.of(
				new AccountIdView(3L, "100000000003"),
				new AccountIdView(4L, "100000000004")
			));
		when(accountRepository.findByIdForUpdate(3L)).thenReturn(Optional.of(activeFrom));
		when(accountRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(closedTo));

		assertThatThrownBy(() -> transactionService.transfer(
			new TransferRequest("100000000003", "100000000004", new BigDecimal("50.00"))
		))
			.isInstanceOf(ConflictException.class)
			.extracting("errorCode")
			.isEqualTo("ACCOUNT_NOT_ACTIVE");

		assertThat(activeFrom.getBalance()).isEqualByComparingTo(new BigDecimal("500.00"));
		assertThat(closedTo.getBalance()).isEqualByComparingTo(new BigDecimal("0.00"));
		verify(transactionRepository, never()).save(any());
	}

	private static Account accountWithStatus(String accountNumber, AccountStatus status) {
		Customer customer = new Customer("Asha Rao", "asha@example.com", "9876543210");
		Account account = new Account(accountNumber, AccountType.SAVINGS, customer);
		ReflectionTestUtils.setField(account, "status", status);
		return account;
	}

	private static Account accountWithIdBalanceAndStatus(
		Long id,
		String accountNumber,
		String balance,
		AccountStatus status
	) {
		Account account = accountWithStatus(accountNumber, status);
		ReflectionTestUtils.setField(account, "id", id);
		ReflectionTestUtils.setField(account, "balance", new BigDecimal(balance));
		return account;
	}
}
