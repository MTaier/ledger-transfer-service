package com.springboot.accounts_service.repository;

import com.springboot.accounts_service.model.transfer.Transfer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface TransferRepository extends JpaRepository<Transfer, Long> {

    Optional<Transfer> findByIdempotencyKey(UUID idempotencyKey);

}
