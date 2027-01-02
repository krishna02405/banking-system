package com.krishna.bank.controller;

import com.krishna.bank.dto.AccountResponse;
import com.krishna.bank.dto.TransactionResponse;
import com.krishna.bank.entity.AccountStatus;
import com.krishna.bank.entity.AccountType;
import com.krishna.bank.entity.TransactionType;
import com.krishna.bank.exception.BadRequestException;
import com.krishna.bank.exception.ConflictException;
import com.krishna.bank.exception.ResourceNotFoundException;
import com.krishna.bank.service.AccountService;
import com.krishna.bank.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AccountController.class)
class AccountControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private AccountService accountService;

	@MockitoBean
	private TransactionService transactionService;

	@Test
	void openAccountReturns201WithLocation() throws Exception {
		AccountResponse created = new AccountResponse(
			3L,
			"000123456789",
			AccountType.SAVINGS,
			new BigDecimal("0.00"),
			AccountStatus.ACTIVE,
			1L,
			Instant.parse("2026-12-31T10:00:00Z")
		);
		when(accountService.openAccount(any())).thenReturn(created);

		mockMvc.perform(post("/api/accounts")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"customerId":1,"type":"SAVINGS"}
					"""))
			.andExpect(status().isCreated())
			.andExpect(header().string("Location", "http://localhost/api/accounts/000123456789"))
			.andExpect(jsonPath("$.accountNumber").value("000123456789"))
			.andExpect(jsonPath("$.type").value("SAVINGS"))
			.andExpect(jsonPath("$.balance").value(0.00))
			.andExpect(jsonPath("$.status").value("ACTIVE"))
			.andExpect(jsonPath("$.customerId").value(1));
	}

	@Test
	void openAccountRejectsInvalidEnumType() throws Exception {
		mockMvc.perform(post("/api/accounts")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"customerId":1,"type":"CRYPTO"}
					"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST_BODY"))
			.andExpect(jsonPath("$.path").value("/api/accounts"));
	}

	@Test
	void openAccountRejectsMissingFields() throws Exception {
		mockMvc.perform(post("/api/accounts")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));
	}

	@Test
	void openAccountReturns404WhenCustomerMissing() throws Exception {
		when(accountService.openAccount(any()))
			.thenThrow(new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Customer not found: 999"));

		mockMvc.perform(post("/api/accounts")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"customerId":999,"type":"CURRENT"}
					"""))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.errorCode").value("CUSTOMER_NOT_FOUND"));
	}

	@Test
	void getAccountReturns400ForMalformedAccountNumber() throws Exception {
		when(accountService.getAccountByNumber("123"))
			.thenThrow(new BadRequestException("INVALID_ACCOUNT_NUMBER", "Account number must be exactly 12 digits"));

		mockMvc.perform(get("/api/accounts/123"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errorCode").value("INVALID_ACCOUNT_NUMBER"));
	}

	@Test
	void getAccountReturns404WhenMissing() throws Exception {
		when(accountService.getAccountByNumber("123456789012"))
			.thenThrow(new ResourceNotFoundException("ACCOUNT_NOT_FOUND", "Account not found: 123456789012"));

		mockMvc.perform(get("/api/accounts/123456789012"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_FOUND"));
	}

	@Test
	void depositReturns200WithTransactionResponse() throws Exception {
		TransactionResponse response = new TransactionResponse(
			10L,
			TransactionType.DEPOSIT,
			new BigDecimal("500.00"),
			null,
			"000123456789",
			new BigDecimal("500.00"),
			Instant.parse("2027-01-02T10:00:00Z")
		);
		when(transactionService.deposit(eq("000123456789"), any())).thenReturn(response);

		mockMvc.perform(post("/api/accounts/000123456789/deposit")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"amount":500}
					"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(10))
			.andExpect(jsonPath("$.type").value("DEPOSIT"))
			.andExpect(jsonPath("$.amount").value(500.00))
			.andExpect(jsonPath("$.fromAccountNumber").isEmpty())
			.andExpect(jsonPath("$.toAccountNumber").value("000123456789"))
			.andExpect(jsonPath("$.balanceAfter").value(500.00));
	}

	@ParameterizedTest
	@ValueSource(strings = {"0", "-1", "10.555", "10.500"})
	void depositRejectsZeroNegativeAndExtraDecimalAmounts(String rawAmount) throws Exception {
		mockMvc.perform(post("/api/accounts/000123456789/deposit")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"amount\":" + rawAmount + "}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
			.andExpect(jsonPath("$.path").value("/api/accounts/000123456789/deposit"));

		verifyNoInteractions(transactionService);
	}

	@Test
	void depositReturns404WhenAccountMissing() throws Exception {
		when(transactionService.deposit(eq("000123456789"), any()))
			.thenThrow(new ResourceNotFoundException("ACCOUNT_NOT_FOUND", "Account not found: 000123456789"));

		mockMvc.perform(post("/api/accounts/000123456789/deposit")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"amount":100.00}
					"""))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_FOUND"));
	}

	@Test
	void depositReturns409WhenAccountNotActive() throws Exception {
		when(transactionService.deposit(eq("000123456789"), any()))
			.thenThrow(new ConflictException("ACCOUNT_NOT_ACTIVE", "Account is FROZEN and cannot send or receive money"));

		mockMvc.perform(post("/api/accounts/000123456789/deposit")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"amount":100.00}
					"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_ACTIVE"));
	}

	@Test
	void withdrawReturns200WithTransactionResponse() throws Exception {
		TransactionResponse response = new TransactionResponse(
			11L,
			TransactionType.WITHDRAWAL,
			new BigDecimal("200.00"),
			"000123456789",
			null,
			new BigDecimal("300.00"),
			Instant.parse("2027-01-02T11:00:00Z")
		);
		when(transactionService.withdraw(eq("000123456789"), any())).thenReturn(response);

		mockMvc.perform(post("/api/accounts/000123456789/withdraw")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"amount":200}
					"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(11))
			.andExpect(jsonPath("$.type").value("WITHDRAWAL"))
			.andExpect(jsonPath("$.amount").value(200.00))
			.andExpect(jsonPath("$.fromAccountNumber").value("000123456789"))
			.andExpect(jsonPath("$.toAccountNumber").isEmpty())
			.andExpect(jsonPath("$.balanceAfter").value(300.00));
	}

	@ParameterizedTest
	@ValueSource(strings = {"0", "-1", "10.555", "10.500"})
	void withdrawRejectsInvalidAmounts(String rawAmount) throws Exception {
		mockMvc.perform(post("/api/accounts/000123456789/withdraw")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"amount\":" + rawAmount + "}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
			.andExpect(jsonPath("$.path").value("/api/accounts/000123456789/withdraw"));

		verifyNoInteractions(transactionService);
	}

	@Test
	void withdrawReturns404WhenAccountMissing() throws Exception {
		when(transactionService.withdraw(eq("000123456789"), any()))
			.thenThrow(new ResourceNotFoundException("ACCOUNT_NOT_FOUND", "Account not found: 000123456789"));

		mockMvc.perform(post("/api/accounts/000123456789/withdraw")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"amount":100.00}
					"""))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_FOUND"));
	}

	@Test
	void withdrawReturns409OnInsufficientBalanceOrInactiveAccount() throws Exception {
		when(transactionService.withdraw(eq("000123456789"), any()))
			.thenThrow(new ConflictException("INSUFFICIENT_BALANCE", "Insufficient balance"));

		mockMvc.perform(post("/api/accounts/000123456789/withdraw")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"amount":999.00}
					"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.errorCode").value("INSUFFICIENT_BALANCE"));

		when(transactionService.withdraw(eq("000123456789"), any()))
			.thenThrow(new ConflictException("ACCOUNT_NOT_ACTIVE", "Account is FROZEN"));

		mockMvc.perform(post("/api/accounts/000123456789/withdraw")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"amount":10.00}
					"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_ACTIVE"));
	}
}
