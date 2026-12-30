package com.krishna.bank.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

@Entity
@Immutable
@Table(
	name = "transactions",
	indexes = {
		@Index(name = "idx_transactions_from_account_created", columnList = "from_account_id, created_at"),
		@Index(name = "idx_transactions_to_account_created", columnList = "to_account_id, created_at"),
		@Index(name = "idx_transactions_created_at", columnList = "created_at")
	}
)
public class Transaction {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private TransactionType type;

	@Column(nullable = false, updatable = false, precision = 19, scale = 2)
	private BigDecimal amount;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "from_account_id", updatable = false, foreignKey = @ForeignKey(name = "fk_transactions_from_account"))
	private Account fromAccount;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "to_account_id", updatable = false, foreignKey = @ForeignKey(name = "fk_transactions_to_account"))
	private Account toAccount;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected Transaction() {
		// Required by JPA.
	}

	private Transaction(TransactionType type, BigDecimal amount, Account fromAccount, Account toAccount) {
		this.type = Objects.requireNonNull(type, "type must not be null");
		this.amount = Objects.requireNonNull(amount, "amount must not be null");
		this.fromAccount = fromAccount;
		this.toAccount = toAccount;
	}

	public static Transaction deposit(Account toAccount, BigDecimal amount) {
		Objects.requireNonNull(toAccount, "toAccount must not be null");
		return new Transaction(TransactionType.DEPOSIT, amount, null, toAccount);
	}

	public static Transaction withdrawal(Account fromAccount, BigDecimal amount) {
		Objects.requireNonNull(fromAccount, "fromAccount must not be null");
		return new Transaction(TransactionType.WITHDRAWAL, amount, fromAccount, null);
	}

	public static Transaction transfer(Account fromAccount, Account toAccount, BigDecimal amount) {
		Objects.requireNonNull(fromAccount, "fromAccount must not be null");
		Objects.requireNonNull(toAccount, "toAccount must not be null");
		return new Transaction(TransactionType.TRANSFER, amount, fromAccount, toAccount);
	}

	@PrePersist
	void onCreate() {
		if (this.createdAt == null) {
			this.createdAt = Instant.now();
		}
	}

	public Long getId() {
		return id;
	}

	public TransactionType getType() {
		return type;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public Account getFromAccount() {
		return fromAccount;
	}

	public Account getToAccount() {
		return toAccount;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
