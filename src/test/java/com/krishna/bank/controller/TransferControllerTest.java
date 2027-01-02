package com.krishna.bank.controller;

import com.krishna.bank.dto.TransactionResponse;
import com.krishna.bank.entity.TransactionType;
import com.krishna.bank.exception.BadRequestException;
import com.krishna.bank.exception.ConflictException;
import com.krishna.bank.exception.ResourceNotFoundException;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TransferController.class)
class TransferControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private TransactionService transactionService;

	@Test
	void transferReturns201WithTransactionResponse() throws Exception {
		TransactionResponse response = new TransactionResponse(
			50L,
			TransactionType.TRANSFER,
			new BigDecimal("200.00"),
			"100000000001",
			"100000000002",
			null,
			Instant.parse("2027-01-02T12:00:00Z")
		);
		when(transactionService.transfer(any())).thenReturn(response);

		mockMvc.perform(post("/api/transfers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"fromAccount":"100000000001","toAccount":"100000000002","amount":200}
					"""))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").value(50))
			.andExpect(jsonPath("$.type").value("TRANSFER"))
			.andExpect(jsonPath("$.amount").value(200.00))
			.andExpect(jsonPath("$.fromAccountNumber").value("100000000001"))
			.andExpect(jsonPath("$.toAccountNumber").value("100000000002"))
			.andExpect(jsonPath("$.balanceAfter").isEmpty());
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"{\"fromAccount\":\"123\",\"toAccount\":\"100000000002\",\"amount\":50}",
		"{\"fromAccount\":\"100000000001\",\"toAccount\":\"bad\",\"amount\":50}",
		"{\"fromAccount\":\"100000000001\",\"toAccount\":\"100000000002\",\"amount\":0}",
		"{\"fromAccount\":\"100000000001\",\"toAccount\":\"100000000002\",\"amount\":-1}",
		"{\"fromAccount\":\"100000000001\",\"toAccount\":\"100000000002\",\"amount\":10.555}",
		"{\"fromAccount\":\"100000000001\",\"toAccount\":\"100000000002\",\"amount\":10.500}"
	})
	void transferRejectsInvalidPayload(String json) throws Exception {
		mockMvc.perform(post("/api/transfers")
				.contentType(MediaType.APPLICATION_JSON)
				.content(json))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
			.andExpect(jsonPath("$.path").value("/api/transfers"));

		verifyNoInteractions(transactionService);
	}

	@Test
	void transferReturns400ForSameAccount() throws Exception {
		when(transactionService.transfer(any()))
			.thenThrow(new BadRequestException("SAME_ACCOUNT_TRANSFER", "Source and destination accounts must differ"));

		mockMvc.perform(post("/api/transfers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"fromAccount":"100000000001","toAccount":"100000000001","amount":50.00}
					"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errorCode").value("SAME_ACCOUNT_TRANSFER"));
	}

	@Test
	void transferReturns404WhenAccountMissing() throws Exception {
		when(transactionService.transfer(any()))
			.thenThrow(new ResourceNotFoundException("ACCOUNT_NOT_FOUND", "Destination account not found"));

		mockMvc.perform(post("/api/transfers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"fromAccount":"100000000001","toAccount":"999999999999","amount":50.00}
					"""))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_FOUND"));
	}

	@Test
	void transferReturns409OnInsufficientBalance() throws Exception {
		when(transactionService.transfer(any()))
			.thenThrow(new ConflictException("INSUFFICIENT_BALANCE", "Insufficient balance"));

		mockMvc.perform(post("/api/transfers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"fromAccount":"100000000001","toAccount":"100000000002","amount":999.00}
					"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.errorCode").value("INSUFFICIENT_BALANCE"));
	}

	@Test
	void transferReturns409OnInactiveAccount() throws Exception {
		when(transactionService.transfer(any()))
			.thenThrow(new ConflictException("ACCOUNT_NOT_ACTIVE", "Account is FROZEN"));

		mockMvc.perform(post("/api/transfers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"fromAccount":"100000000001","toAccount":"100000000002","amount":10.00}
					"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_ACTIVE"));
	}
}
