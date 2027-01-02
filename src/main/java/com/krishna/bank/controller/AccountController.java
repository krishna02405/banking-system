package com.krishna.bank.controller;

import com.krishna.bank.dto.AccountResponse;
import com.krishna.bank.dto.AmountRequest;
import com.krishna.bank.dto.CreateAccountRequest;
import com.krishna.bank.dto.TransactionResponse;
import com.krishna.bank.service.AccountService;
import com.krishna.bank.service.TransactionService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

	private final AccountService accountService;
	private final TransactionService transactionService;

	public AccountController(AccountService accountService, TransactionService transactionService) {
		this.accountService = accountService;
		this.transactionService = transactionService;
	}

	@PostMapping
	public ResponseEntity<AccountResponse> openAccount(@Valid @RequestBody CreateAccountRequest request) {
		AccountResponse created = accountService.openAccount(request);
		URI location = ServletUriComponentsBuilder.fromCurrentRequest()
			.path("/{number}")
			.buildAndExpand(created.accountNumber())
			.toUri();
		return ResponseEntity.created(location).body(created);
	}

	@GetMapping("/{number}")
	public ResponseEntity<AccountResponse> getAccount(@PathVariable String number) {
		return ResponseEntity.ok(accountService.getAccountByNumber(number));
	}

	@PostMapping("/{number}/deposit")
	public ResponseEntity<TransactionResponse> deposit(
		@PathVariable String number,
		@Valid @RequestBody AmountRequest request
	) {
		return ResponseEntity.ok(transactionService.deposit(number, request));
	}

	@PostMapping("/{number}/withdraw")
	public ResponseEntity<TransactionResponse> withdraw(
		@PathVariable String number,
		@Valid @RequestBody AmountRequest request
	) {
		return ResponseEntity.ok(transactionService.withdraw(number, request));
	}
}
