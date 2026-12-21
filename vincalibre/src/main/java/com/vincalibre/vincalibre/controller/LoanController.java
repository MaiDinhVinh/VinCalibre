package com.vincalibre.vincalibre.controller;

import com.vincalibre.vincalibre.dto.common.PageResponse;
import com.vincalibre.vincalibre.dto.loan.CheckoutRequest;
import com.vincalibre.vincalibre.dto.loan.LoanResponse;
import com.vincalibre.vincalibre.dto.loan.ReturnResponse;
import com.vincalibre.vincalibre.security.SecurityUtils;
import com.vincalibre.vincalibre.service.LoanService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/loans")
public class LoanController {

    private final LoanService loanService;

    public LoanController(LoanService loanService) {
        this.loanService = loanService;
    }

    @GetMapping
    public PageResponse<LoanResponse> search(@RequestParam(required = false) String status,
                                             @RequestParam(required = false) Integer memberId,
                                             @RequestParam(required = false) Integer copyId,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size) {
        return loanService.search(status, memberId, copyId, page, size);
    }

    @GetMapping("/my")
    public PageResponse<LoanResponse> myLoans(@RequestParam(required = false) Boolean activeOnly,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        return loanService.findMemberLoans(SecurityUtils.currentUserId(), activeOnly,
                SecurityUtils.currentUser(), page, size);
    }

    @GetMapping("/overdue")
    public PageResponse<LoanResponse> overdue(@RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        return loanService.findOverdue(page, size);
    }

    @GetMapping("/{id}")
    public LoanResponse get(@PathVariable Integer id) {
        return loanService.findById(id, SecurityUtils.currentUser());
    }

    @PostMapping("/checkout")
    public ResponseEntity<LoanResponse> checkout(@Valid @RequestBody CheckoutRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(loanService.checkout(request, SecurityUtils.currentUserId()));
    }

    @PostMapping("/{id}/return")
    public ReturnResponse returnLoan(@PathVariable Integer id) {
        return loanService.returnLoan(id, SecurityUtils.currentUserId());
    }

    @PostMapping("/{id}/renew")
    public LoanResponse renew(@PathVariable Integer id) {
        return loanService.renewLoan(id, SecurityUtils.currentUser());
    }
}
