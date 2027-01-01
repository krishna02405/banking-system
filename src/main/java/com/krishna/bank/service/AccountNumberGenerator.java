package com.krishna.bank.service;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;

@Component
public class AccountNumberGenerator {

	private static final long BOUND = 1_000_000_000_000L;

	private final SecureRandom random = new SecureRandom();

	public String generate() {
		long value = random.nextLong(BOUND);
		return String.format("%012d", value);
	}
}
