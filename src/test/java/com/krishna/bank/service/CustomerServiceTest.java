package com.krishna.bank.service;

import com.krishna.bank.dto.CreateCustomerRequest;
import com.krishna.bank.dto.CustomerResponse;
import com.krishna.bank.entity.Customer;
import com.krishna.bank.exception.ConflictException;
import com.krishna.bank.exception.ResourceNotFoundException;
import com.krishna.bank.repository.CustomerRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

	@Mock
	private CustomerRepository customerRepository;

	@InjectMocks
	private CustomerService customerService;

	@Test
	void createCustomerNormalizesFieldsAndReturnsResponse() {
		when(customerRepository.existsByEmail("asha@example.com")).thenReturn(false);
		when(customerRepository.save(any(Customer.class))).thenAnswer(invocation -> {
			Customer customer = invocation.getArgument(0);
			ReflectionTestUtils.setField(customer, "id", 10L);
			ReflectionTestUtils.setField(customer, "createdAt", Instant.parse("2026-12-31T10:00:00Z"));
			return customer;
		});

		CustomerResponse response = customerService.createCustomer(
			new CreateCustomerRequest("  Asha Rao  ", "Asha@Example.COM", "  9876543210  ")
		);

		ArgumentCaptor<Customer> captor = ArgumentCaptor.forClass(Customer.class);
		verify(customerRepository).save(captor.capture());
		assertThat(captor.getValue().getName()).isEqualTo("Asha Rao");
		assertThat(captor.getValue().getEmail()).isEqualTo("asha@example.com");
		assertThat(captor.getValue().getPhone()).isEqualTo("9876543210");

		assertThat(response.id()).isEqualTo(10L);
		assertThat(response.name()).isEqualTo("Asha Rao");
		assertThat(response.email()).isEqualTo("asha@example.com");
		assertThat(response.phone()).isEqualTo("9876543210");
		assertThat(response.createdAt()).isEqualTo(Instant.parse("2026-12-31T10:00:00Z"));
	}

	@Test
	void createCustomerRejectsDuplicateEmail() {
		when(customerRepository.existsByEmail("dup@example.com")).thenReturn(true);

		assertThatThrownBy(() -> customerService.createCustomer(
			new CreateCustomerRequest("Dup User", "DUP@example.com", "9999999999")
		))
			.isInstanceOf(ConflictException.class)
			.extracting("errorCode")
			.isEqualTo("DUPLICATE_EMAIL");

		verify(customerRepository, never()).save(any());
	}

	@Test
	void getCustomerByIdReturnsCustomer() {
		Customer customer = new Customer("Ravi", "ravi@example.com", "9876500000");
		ReflectionTestUtils.setField(customer, "id", 5L);
		ReflectionTestUtils.setField(customer, "createdAt", Instant.parse("2026-12-31T11:00:00Z"));
		when(customerRepository.findById(5L)).thenReturn(Optional.of(customer));

		CustomerResponse response = customerService.getCustomerById(5L);

		assertThat(response.id()).isEqualTo(5L);
		assertThat(response.email()).isEqualTo("ravi@example.com");
	}

	@Test
	void getCustomerByIdThrowsWhenMissing() {
		when(customerRepository.findById(99L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> customerService.getCustomerById(99L))
			.isInstanceOf(ResourceNotFoundException.class)
			.extracting("errorCode")
			.isEqualTo("CUSTOMER_NOT_FOUND");
	}
}
