package com.krishna.bank.service;

import com.krishna.bank.dto.CreateCustomerRequest;
import com.krishna.bank.dto.CustomerResponse;
import com.krishna.bank.entity.Customer;
import com.krishna.bank.exception.ConflictException;
import com.krishna.bank.exception.ResourceNotFoundException;
import com.krishna.bank.repository.CustomerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class CustomerService {

	private final CustomerRepository customerRepository;

	public CustomerService(CustomerRepository customerRepository) {
		this.customerRepository = customerRepository;
	}

	@Transactional
	public CustomerResponse createCustomer(CreateCustomerRequest request) {
		String name = request.name().trim();
		String email = request.email().trim().toLowerCase(Locale.ROOT);
		String phone = request.phone().trim();

		if (customerRepository.existsByEmail(email)) {
			throw new ConflictException("DUPLICATE_EMAIL", "A customer with this email already exists");
		}

		Customer saved = customerRepository.save(new Customer(name, email, phone));
		return CustomerResponse.from(saved);
	}

	@Transactional(readOnly = true)
	public CustomerResponse getCustomerById(Long id) {
		Customer customer = customerRepository.findById(id)
			.orElseThrow(() -> new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Customer not found: " + id));
		return CustomerResponse.from(customer);
	}
}
