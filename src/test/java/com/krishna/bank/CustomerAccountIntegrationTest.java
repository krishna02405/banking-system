package com.krishna.bank;

import com.krishna.bank.dto.AccountResponse;
import com.krishna.bank.dto.CreateAccountRequest;
import com.krishna.bank.dto.CreateCustomerRequest;
import com.krishna.bank.dto.CustomerResponse;
import com.krishna.bank.entity.AccountType;
import com.krishna.bank.service.AccountService;
import com.krishna.bank.service.CustomerService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CustomerAccountIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private CustomerService customerService;

	@Autowired
	private AccountService accountService;

	@Test
	void createAndViewCustomerAndAccountEndToEnd() throws Exception {
		CustomerResponse customer = customerService.createCustomer(
			new CreateCustomerRequest("Asha Rao", "ASHA.INT@example.com", "9876543210")
		);

		mockMvc.perform(get("/api/customers/" + customer.id()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.email").value("asha.int@example.com"))
			.andExpect(jsonPath("$.name").value("Asha Rao"));

		AccountResponse account = accountService.openAccount(
			new CreateAccountRequest(customer.id(), AccountType.SAVINGS)
		);
		assertThat(account.accountNumber()).matches("^\\d{12}$");
		assertThat(account.balance()).isEqualByComparingTo(new BigDecimal("0.00"));

		mockMvc.perform(get("/api/accounts/" + account.accountNumber()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.accountNumber").value(account.accountNumber()))
			.andExpect(jsonPath("$.type").value("SAVINGS"))
			.andExpect(jsonPath("$.balance").value(0.00))
			.andExpect(jsonPath("$.status").value("ACTIVE"))
			.andExpect(jsonPath("$.customerId").value(customer.id()));
	}

	@Test
	void duplicateEmailReturns409OverHttp() throws Exception {
		mockMvc.perform(post("/api/customers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"name":"First","email":"dup.int@example.com","phone":"1111111111"}
					"""))
			.andExpect(status().isCreated());

		mockMvc.perform(post("/api/customers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"name":"Second","email":"DUP.INT@example.com","phone":"2222222222"}
					"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.errorCode").value("DUPLICATE_EMAIL"));
	}

	@Test
	void openAccountForMissingCustomerReturns404() throws Exception {
		mockMvc.perform(post("/api/accounts")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"customerId":999999,"type":"CURRENT"}
					"""))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.errorCode").value("CUSTOMER_NOT_FOUND"));
	}
}
