package com.example.pinkok_backend.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** 개별 금액(CUSTOM) 지출에서 팀원 한 명이 부담하는 금액 */
@Entity
@Table(name = "expense_shares",
        uniqueConstraints = @UniqueConstraint(name = "uk_expense_shares_expense_user",
                columnNames = {"expense_id", "user_id"}))
@Getter
@Setter
public class ExpenseShare {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "expense_id", nullable = false)
    private Expense expense;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /** 이 사람이 부담할 금액 (원, 0 이상) */
    @Column(nullable = false)
    private Long amount;
}
