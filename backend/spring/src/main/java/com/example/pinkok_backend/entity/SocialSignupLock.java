package com.example.pinkok_backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 같은 소셜 계정의 동시 가입을 한 줄로 세우기 위한 잠금 행. 키는 제공자+소셜 ID 의 SHA-256. */
@Entity
@Table(name = "social_signup_locks")
public class SocialSignupLock {

    @Id
    @Column(name = "lock_key", length = 64)
    private String lockKey;

    protected SocialSignupLock() {
    }

    public SocialSignupLock(String lockKey) {
        this.lockKey = lockKey;
    }
}
