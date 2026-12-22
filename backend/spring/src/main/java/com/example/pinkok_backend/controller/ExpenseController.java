package com.example.pinkok_backend.controller;

import com.example.pinkok_backend.dto.ExpenseListResponse;
import com.example.pinkok_backend.dto.ExpenseRequest;
import com.example.pinkok_backend.dto.ExpenseResponse;
import com.example.pinkok_backend.dto.SettlementResponse;
import com.example.pinkok_backend.security.CurrentUserId;
import com.example.pinkok_backend.service.ExpenseService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** 여행 경비 정산 */
@RestController
public class ExpenseController {

    private final ExpenseService expenseService;

    public ExpenseController(ExpenseService expenseService) {
        this.expenseService = expenseService;
    }

    @GetMapping("/trips/{tripId}/expenses")
    public ExpenseListResponse list(@CurrentUserId Long userId, @PathVariable Long tripId) {
        return expenseService.list(tripId, userId);
    }

    @PostMapping("/trips/{tripId}/expenses")
    public ResponseEntity<ExpenseResponse> create(@CurrentUserId Long userId, @PathVariable Long tripId,
                                                  @Valid @RequestBody ExpenseRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(expenseService.create(tripId, userId, request));
    }

    /** 수정. 추가할 때처럼 전체 값을 다시 보낸다 */
    @PutMapping("/expenses/{expenseId}")
    public ExpenseResponse update(@CurrentUserId Long userId, @PathVariable Long expenseId,
                                  @Valid @RequestBody ExpenseRequest request) {
        return expenseService.update(expenseId, userId, request);
    }

    @DeleteMapping("/expenses/{expenseId}")
    public ResponseEntity<Void> delete(@CurrentUserId Long userId, @PathVariable Long expenseId) {
        expenseService.delete(expenseId, userId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/trips/{tripId}/settlement")
    public SettlementResponse settlement(@CurrentUserId Long userId, @PathVariable Long tripId) {
        return expenseService.settlement(tripId, userId);
    }
}
