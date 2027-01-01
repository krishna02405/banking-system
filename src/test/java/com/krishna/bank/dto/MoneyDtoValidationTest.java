package com.krishna.bank.dto;

import com.krishna.bank.entity.Account;
import com.krishna.bank.entity.AccountType;
import com.krishna.bank.entity.Customer;
import com.krishna.bank.entity.Transaction;
import com.krishna.bank.entity.TransactionType;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class MoneyDtoValidationTest {

	private static ValidatorFactory validatorFactory;
	private static Validator validator;

	@BeforeAll
	static void setUpValidator() {
		validatorFactory = Validation.buildDefaultValidatorFactory();
		validator = validatorFactory.getValidator();
	}

	@AfterAll
	static void closeValidatorFactory() {
		if (validatorFactory != null) {
			validatorFactory.close();
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"0.01", "500", "500.5", "500.50", "99999999999999999.99"})
	void amountRequestAcceptsValidAmounts(String rawAmount) {
		AmountRequest request = new AmountRequest(new BigDecimal(rawAmount));

		Set<ConstraintViolation<AmountRequest>> violations = validator.validate(request);

		assertThat(violations).isEmpty();
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"0", "0.00", "-1", "-0.01", "10.555", "10.500", "100000000000000000.00"})
	void amountRequestRejectsInvalidAmounts(String rawAmount) {
		BigDecimal amount = rawAmount != null ? new BigDecimal(rawAmount) : null;
		AmountRequest request = new AmountRequest(amount);

		Set<ConstraintViolation<AmountRequest>> violations = validator.validate(request);

		assertThat(violations).isNotEmpty();
		assertThat(violations)
			.extracting(v -> v.getPropertyPath().toString())
			.contains("amount");
	}

	@Test
	void transferRequestAcceptsValidPayload() {
		TransferRequest request = new TransferRequest(
			"100000000001",
			"100000000002",
			new BigDecimal("250.75")
		);

		Set<ConstraintViolation<TransferRequest>> violations = validator.validate(request);

		assertThat(violations).isEmpty();
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", "   ", "12345", "12345678901a"})
	void transferRequestRejectsInvalidFromAccount(String fromAccount) {
		TransferRequest request = new TransferRequest(
			fromAccount,
			"100000000002",
			new BigDecimal("100.00")
		);

		Set<ConstraintViolation<TransferRequest>> violations = validator.validate(request);

		assertThat(violations).isNotEmpty();
		assertThat(violations)
			.extracting(v -> v.getPropertyPath().toString())
			.contains("fromAccount");
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", "   ", "12345", "12345678901a"})
	void transferRequestRejectsInvalidToAccount(String toAccount) {
		TransferRequest request = new TransferRequest(
			"100000000001",
			toAccount,
			new BigDecimal("100.00")
		);

		Set<ConstraintViolation<TransferRequest>> violations = validator.validate(request);

		assertThat(violations).isNotEmpty();
		assertThat(violations)
			.extracting(v -> v.getPropertyPath().toString())
			.contains("toAccount");
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"0", "-1", "10.555"})
	void transferRequestRejectsInvalidAmount(String rawAmount) {
		BigDecimal amount = rawAmount != null ? new BigDecimal(rawAmount) : null;
		TransferRequest request = new TransferRequest("100000000001", "100000000002", amount);

		Set<ConstraintViolation<TransferRequest>> violations = validator.validate(request);

		assertThat(violations).isNotEmpty();
		assertThat(violations)
			.extracting(v -> v.getPropertyPath().toString())
			.contains("amount");
	}

	@Test
	void transactionResponseMapsDepositWithdrawalAndTransfer() {
		Customer customer = new Customer("Asha Rao", "asha@example.com", "9876543210");
		Account first = new Account("100000000001", AccountType.SAVINGS, customer);
		Account second = new Account("100000000002", AccountType.CURRENT, customer);
		Instant timestamp = Instant.parse("2027-01-02T02:00:00Z");

		Transaction deposit = Transaction.deposit(first, new BigDecimal("500.00"));
		ReflectionTestUtils.setField(deposit, "id", 1L);
		ReflectionTestUtils.setField(deposit, "createdAt", timestamp);
		TransactionResponse depositResponse = TransactionResponse.from(deposit, new BigDecimal("500.00"));

		assertThat(depositResponse.id()).isEqualTo(1L);
		assertThat(depositResponse.type()).isEqualTo(TransactionType.DEPOSIT);
		assertThat(depositResponse.amount()).isEqualByComparingTo(new BigDecimal("500.00"));
		assertThat(depositResponse.fromAccountNumber()).isNull();
		assertThat(depositResponse.toAccountNumber()).isEqualTo("100000000001");
		assertThat(depositResponse.balanceAfter()).isEqualByComparingTo(new BigDecimal("500.00"));
		assertThat(depositResponse.createdAt()).isEqualTo(timestamp);

		Transaction withdrawal = Transaction.withdrawal(first, new BigDecimal("150.00"));
		ReflectionTestUtils.setField(withdrawal, "id", 2L);
		ReflectionTestUtils.setField(withdrawal, "createdAt", timestamp);
		TransactionResponse withdrawalResponse = TransactionResponse.from(withdrawal, new BigDecimal("350.00"));

		assertThat(withdrawalResponse.id()).isEqualTo(2L);
		assertThat(withdrawalResponse.type()).isEqualTo(TransactionType.WITHDRAWAL);
		assertThat(withdrawalResponse.amount()).isEqualByComparingTo(new BigDecimal("150.00"));
		assertThat(withdrawalResponse.fromAccountNumber()).isEqualTo("100000000001");
		assertThat(withdrawalResponse.toAccountNumber()).isNull();
		assertThat(withdrawalResponse.balanceAfter()).isEqualByComparingTo(new BigDecimal("350.00"));
		assertThat(withdrawalResponse.createdAt()).isEqualTo(timestamp);

		Transaction transfer = Transaction.transfer(first, second, new BigDecimal("200.00"));
		ReflectionTestUtils.setField(transfer, "id", 3L);
		ReflectionTestUtils.setField(transfer, "createdAt", timestamp);
		TransactionResponse transferResponse = TransactionResponse.from(transfer);

		assertThat(transferResponse.id()).isEqualTo(3L);
		assertThat(transferResponse.type()).isEqualTo(TransactionType.TRANSFER);
		assertThat(transferResponse.amount()).isEqualByComparingTo(new BigDecimal("200.00"));
		assertThat(transferResponse.fromAccountNumber()).isEqualTo("100000000001");
		assertThat(transferResponse.toAccountNumber()).isEqualTo("100000000002");
		assertThat(transferResponse.balanceAfter()).isNull();
		assertThat(transferResponse.createdAt()).isEqualTo(timestamp);
	}
}
