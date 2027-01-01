package com.krishna.bank.controller;

import com.krishna.bank.dto.CustomerResponse;
import com.krishna.bank.exception.ConflictException;
import com.krishna.bank.exception.ResourceNotFoundException;
import com.krishna.bank.service.CustomerService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CustomerController.class)
class CustomerControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private CustomerService customerService;

	@Test
	void createCustomerReturns201WithLocation() throws Exception {
		CustomerResponse created = new CustomerResponse(
			1L,
			"Asha Rao",
			"asha@example.com",
			"9876543210",
			Instant.parse("2026-12-31T10:00:00Z")
		);
		when(customerService.createCustomer(any())).thenReturn(created);

		mockMvc.perform(post("/api/customers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"name":"Asha Rao","email":"asha@example.com","phone":"9876543210"}
					"""))
			.andExpect(status().isCreated())
			.andExpect(header().string("Location", "http://localhost/api/customers/1"))
			.andExpect(jsonPath("$.id").value(1))
			.andExpect(jsonPath("$.email").value("asha@example.com"));
	}

	@Test
	void createCustomerRejectsInvalidInput() throws Exception {
		mockMvc.perform(post("/api/customers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"name":"","email":"not-an-email","phone":""}
					"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.timestamp").exists())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
			.andExpect(jsonPath("$.path").value("/api/customers"));
	}

	@Test
	void createCustomerReturns409OnDuplicateEmail() throws Exception {
		when(customerService.createCustomer(any()))
			.thenThrow(new ConflictException("DUPLICATE_EMAIL", "A customer with this email already exists"));

		mockMvc.perform(post("/api/customers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"name":"Asha","email":"dup@example.com","phone":"9876543210"}
					"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.errorCode").value("DUPLICATE_EMAIL"))
			.andExpect(jsonPath("$.path").value("/api/customers"));
	}

	@Test
	void getCustomerReturns404WhenMissing() throws Exception {
		when(customerService.getCustomerById(99L))
			.thenThrow(new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Customer not found: 99"));

		mockMvc.perform(get("/api/customers/99"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.errorCode").value("CUSTOMER_NOT_FOUND"))
			.andExpect(jsonPath("$.path").value("/api/customers/99"));
	}

	@Test
	void getCustomerReturns400ForNonNumericId() throws Exception {
		mockMvc.perform(get("/api/customers/abc"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errorCode").value("INVALID_PARAMETER"))
			.andExpect(jsonPath("$.path").value("/api/customers/abc"));
	}

	@Test
	void unexpectedErrorReturnsGeneric500WithoutStackTrace() throws Exception {
		when(customerService.getCustomerById(1L)).thenThrow(new RuntimeException("secret db detail"));

		mockMvc.perform(get("/api/customers/1"))
			.andExpect(status().isInternalServerError())
			.andExpect(jsonPath("$.status").value(500))
			.andExpect(jsonPath("$.errorCode").value("INTERNAL_ERROR"))
			.andExpect(jsonPath("$.message").value("An unexpected error occurred"))
			.andExpect(jsonPath("$.trace").doesNotExist());
	}
}
