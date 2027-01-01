package com.krishna.bank.service;

import com.krishna.bank.dto.AccountResponse;
import com.krishna.bank.dto.CreateAccountRequest;
import com.krishna.bank.entity.Account;
import com.krishna.bank.entity.AccountStatus;
import com.krishna.bank.entity.AccountType;
import com.krishna.bank.entity.Customer;
import com.krishna.bank.exception.BadRequestException;
import com.krishna.bank.exception.ConflictException;
import com.krishna.bank.exception.ResourceNotFoundException;
import com.krishna.bank.repository.AccountRepository;
import com.krishna.bank.repository.CustomerRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

	@Mock
	private AccountRepository accountRepository;

	@Mock
	private CustomerRepository customerRepository;

	@Mock
	private AccountNumberGenerator accountNumberGenerator;

	@InjectMocks
	private AccountService accountService;

	@Test
	void openAccountRetriesCollisionAndReturnsActiveZeroBalanceAccount() {
		Customer customer = customerWithId(7L);
		when(customerRepository.findById(7L)).thenReturn(Optional.of(customer));
		when(accountNumberGenerator.generate()).thenReturn("000000000001", "000000000002");
		when(accountRepository.existsByAccountNumber("000000000001")).thenReturn(true);
		when(accountRepository.existsByAccountNumber("000000000002")).thenReturn(false);
		when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> {
			Account account = invocation.getArgument(0);
			ReflectionTestUtils.setField(account, "id", 20L);
			ReflectionTestUtils.setField(account, "createdAt", Instant.parse("2026-12-31T12:00:00Z"));
			return account;
		});

		AccountResponse response = accountService.openAccount(new CreateAccountRequest(7L, AccountType.SAVINGS));

		verify(accountNumberGenerator, times(2)).generate();
		assertThat(response.id()).isEqualTo(20L);
		assertThat(response.accountNumber()).isEqualTo("000000000002");
		assertThat(response.type()).isEqualTo(AccountType.SAVINGS);
		assertThat(response.balance()).isEqualByComparingTo(new BigDecimal("0.00"));
		assertThat(response.balance().scale()).isEqualTo(2);
		assertThat(response.status()).isEqualTo(AccountStatus.ACTIVE);
		assertThat(response.customerId()).isEqualTo(7L);
	}

	@Test
	void openAccountThrowsWhenCustomerMissing() {
		when(customerRepository.findById(404L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> accountService.openAccount(new CreateAccountRequest(404L, AccountType.CURRENT)))
			.isInstanceOf(ResourceNotFoundException.class)
			.extracting("errorCode")
			.isEqualTo("CUSTOMER_NOT_FOUND");

		verify(accountRepository, never()).save(any());
	}

	@Test
	void openAccountFailsAfterMaxCollisions() {
		Customer customer = customerWithId(7L);
		when(customerRepository.findById(7L)).thenReturn(Optional.of(customer));
		when(accountNumberGenerator.generate()).thenReturn("111111111111");
		when(accountRepository.existsByAccountNumber("111111111111")).thenReturn(true);

		assertThatThrownBy(() -> accountService.openAccount(new CreateAccountRequest(7L, AccountType.SAVINGS)))
			.isInstanceOf(ConflictException.class)
			.extracting("errorCode")
			.isEqualTo("ACCOUNT_NUMBER_GENERATION_FAILED");

		verify(accountNumberGenerator, times(10)).generate();
		verify(accountRepository, never()).save(any());
	}

	@Test
	void getAccountByNumberRejectsMalformedNumber() {
		assertThatThrownBy(() -> accountService.getAccountByNumber("12345"))
			.isInstanceOf(BadRequestException.class)
			.extracting("errorCode")
			.isEqualTo("INVALID_ACCOUNT_NUMBER");

		assertThatThrownBy(() -> accountService.getAccountByNumber("12345678901a"))
			.isInstanceOf(BadRequestException.class)
			.extracting("errorCode")
			.isEqualTo("INVALID_ACCOUNT_NUMBER");

		verify(accountRepository, never()).findByAccountNumber(any());
	}

	@Test
	void getAccountByNumberThrowsWhenMissing() {
		when(accountRepository.findByAccountNumber("123456789012")).thenReturn(Optional.empty());

		assertThatThrownBy(() -> accountService.getAccountByNumber("123456789012"))
			.isInstanceOf(ResourceNotFoundException.class)
			.extracting("errorCode")
			.isEqualTo("ACCOUNT_NOT_FOUND");
	}

	@Test
	void accountNumberGeneratorProducesTwelveDigits() {
		AccountNumberGenerator generator = new AccountNumberGenerator();
		for (int i = 0; i < 50; i++) {
			assertThat(generator.generate()).matches("^\\d{12}$");
		}
	}

	private Customer customerWithId(Long id) {
		Customer customer = new Customer("Asha", "asha@example.com", "9876543210");
		ReflectionTestUtils.setField(customer, "id", id);
		return customer;
	}
}
