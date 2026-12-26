package com.example.pinkok_backend.repository;

import com.example.pinkok_backend.entity.SocialSignupLock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SocialSignupLockRepository extends JpaRepository<SocialSignupLock, String> {

    /** 트랜잭션이 끝날 때까지 이 행을 잠근다 (SELECT ... FOR UPDATE). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from SocialSignupLock l where l.lockKey = :lockKey")
    SocialSignupLock lock(@Param("lockKey") String lockKey);
}
