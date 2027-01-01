package com.krishna.bank.entity;

import com.krishna.bank.exception.BadRequestException;
import com.krishna.bank.exception.ConflictException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountTest {

	@Test
	void creditIncreasesBalanceAndNormalizesScaleToTwoDecimals() {
		Account account = newActiveAccount();

		account.credit(new BigDecimal("500"));
		assertThat(account.getBalance()).isEqualByComparingTo(new BigDecimal("500.00"));
		assertThat(account.getBalance().scale()).isEqualTo(2);

		account.credit(new BigDecimal("25.5"));
		assertThat(account.getBalance()).isEqualByComparingTo(new BigDecimal("525.50"));
		assertThat(account.getBalance().scale()).isEqualTo(2);
	}

	@Test
	void creditRejectsZeroNegativeOrMoreThanTwoDecimalPlaces() {
		Account account = newActiveAccount();

		assertThatThrownBy(() -> account.credit(BigDecimal.ZERO))
			.isInstanceOf(BadRequestException.class)
			.extracting("errorCode")
			.isEqualTo("INVALID_AMOUNT");

		assertThatThrownBy(() -> account.credit(new BigDecimal("-1.00")))
			.isInstanceOf(BadRequestException.class)
			.extracting("errorCode")
			.isEqualTo("INVALID_AMOUNT");

		assertThatThrownBy(() -> account.credit(new BigDecimal("10.555")))
			.isInstanceOf(BadRequestException.class)
			.extracting("errorCode")
			.isEqualTo("INVALID_AMOUNT");

		assertThatThrownBy(() -> account.credit(new BigDecimal("10.500")))
			.isInstanceOf(BadRequestException.class)
			.extracting("errorCode")
			.isEqualTo("INVALID_AMOUNT");

		assertThat(account.getBalance()).isEqualByComparingTo(new BigDecimal("0.00"));
	}

	@Test
	void creditRejectsOverflowBeyondDecimal19Scale2() {
		Account account = newActiveAccount();
		account.credit(Account.MAX_BALANCE);

		assertThatThrownBy(() -> account.credit(new BigDecimal("0.01")))
			.isInstanceOf(ConflictException.class)
			.extracting("errorCode")
			.isEqualTo("BALANCE_LIMIT_EXCEEDED");

		assertThat(account.getBalance()).isEqualByComparingTo(Account.MAX_BALANCE);
	}

	@Test
	void creditRejectsFrozenAndClosedAccounts() {
		Account frozen = newAccountWithStatus(AccountStatus.FROZEN);
		assertThatThrownBy(() -> frozen.credit(new BigDecimal("100.00")))
			.isInstanceOf(ConflictException.class)
			.extracting("errorCode")
			.isEqualTo("ACCOUNT_NOT_ACTIVE");

		Account closed = newAccountWithStatus(AccountStatus.CLOSED);
		assertThatThrownBy(() -> closed.credit(new BigDecimal("100.00")))
			.isInstanceOf(ConflictException.class)
			.extracting("errorCode")
			.isEqualTo("ACCOUNT_NOT_ACTIVE");
	}

	@Test
	void debitAllowsExactBalanceAndRejectsInsufficientBalance() {
		Account account = newActiveAccount();
		account.credit(new BigDecimal("300.00"));

		assertThatThrownBy(() -> account.debit(new BigDecimal("300.01")))
			.isInstanceOf(ConflictException.class)
			.extracting("errorCode")
			.isEqualTo("INSUFFICIENT_BALANCE");
		assertThat(account.getBalance()).isEqualByComparingTo(new BigDecimal("300.00"));

		account.debit(new BigDecimal("300"));
		assertThat(account.getBalance()).isEqualByComparingTo(new BigDecimal("0.00"));
		assertThat(account.getBalance().scale()).isEqualTo(2);
	}

	@Test
	void debitRejectsFrozenAndClosedAccounts() {
		Account frozen = newActiveAccount();
		frozen.credit(new BigDecimal("100.00"));
		ReflectionTestUtils.setField(frozen, "status", AccountStatus.FROZEN);

		assertThatThrownBy(() -> frozen.debit(new BigDecimal("50.00")))
			.isInstanceOf(ConflictException.class)
			.extracting("errorCode")
			.isEqualTo("ACCOUNT_NOT_ACTIVE");
		assertThat(frozen.getBalance()).isEqualByComparingTo(new BigDecimal("100.00"));

		Account closed = newAccountWithStatus(AccountStatus.CLOSED);
		assertThatThrownBy(() -> closed.debit(new BigDecimal("10.00")))
			.isInstanceOf(ConflictException.class)
			.extracting("errorCode")
			.isEqualTo("ACCOUNT_NOT_ACTIVE");
	}

	private static Account newActiveAccount() {
		Customer customer = new Customer("Asha Rao", "asha@example.com", "9876543210");
		return new Account("100000000001", AccountType.SAVINGS, customer);
	}

	private static Account newAccountWithStatus(AccountStatus status) {
		Account account = newActiveAccount();
		ReflectionTestUtils.setField(account, "status", status);
		return account;
	}
}
