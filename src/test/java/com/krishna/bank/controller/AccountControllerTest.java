package com.krishna.bank.controller;

import com.krishna.bank.dto.AccountResponse;
import com.krishna.bank.entity.AccountStatus;
import com.krishna.bank.entity.AccountType;
import com.krishna.bank.exception.BadRequestException;
import com.krishna.bank.exception.ResourceNotFoundException;
import com.krishna.bank.service.AccountService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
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
}
