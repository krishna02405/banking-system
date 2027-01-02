package com.krishna.bank.service;

import com.krishna.bank.dto.AmountRequest;
import com.krishna.bank.dto.TransactionResponse;
import com.krishna.bank.entity.Account;
import com.krishna.bank.entity.AccountStatus;
import com.krishna.bank.entity.AccountType;
import com.krishna.bank.entity.Customer;
import com.krishna.bank.entity.Transaction;
import com.krishna.bank.entity.TransactionType;
import com.krishna.bank.exception.BadRequestException;
import com.krishna.bank.exception.ConflictException;
import com.krishna.bank.exception.ResourceNotFoundException;
import com.krishna.bank.repository.AccountRepository;
import com.krishna.bank.repository.TransactionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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

	private static Account accountWithStatus(String accountNumber, AccountStatus status) {
		Customer customer = new Customer("Asha Rao", "asha@example.com", "9876543210");
		Account account = new Account(accountNumber, AccountType.SAVINGS, customer);
		ReflectionTestUtils.setField(account, "status", status);
		return account;
	}
}
