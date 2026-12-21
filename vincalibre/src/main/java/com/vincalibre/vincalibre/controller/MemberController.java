package com.vincalibre.vincalibre.controller;

import com.vincalibre.vincalibre.dto.common.PageResponse;
import com.vincalibre.vincalibre.dto.loan.LoanResponse;
import com.vincalibre.vincalibre.dto.member.AccountStatusUpdateRequest;
import com.vincalibre.vincalibre.dto.member.MemberCreateRequest;
import com.vincalibre.vincalibre.dto.member.MemberResponse;
import com.vincalibre.vincalibre.dto.member.MemberUpdateRequest;
import com.vincalibre.vincalibre.model.enums.AccountStatus;
import com.vincalibre.vincalibre.security.SecurityUtils;
import com.vincalibre.vincalibre.service.LoanService;
import com.vincalibre.vincalibre.service.MemberService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/members")
public class MemberController {

    private final MemberService memberService;
    private final LoanService loanService;

    public MemberController(MemberService memberService, LoanService loanService) {
        this.memberService = memberService;
        this.loanService = loanService;
    }

    @GetMapping
    public PageResponse<MemberResponse> search(@RequestParam(required = false) AccountStatus status,
                                               @RequestParam(required = false) String q,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "20") int size) {
        return memberService.search(status, q, page, size);
    }

    @GetMapping("/{id}")
    public MemberResponse get(@PathVariable Integer id) {
        return memberService.findById(id, SecurityUtils.currentUser());
    }

    @GetMapping("/{id}/loans")
    public PageResponse<LoanResponse> loans(@PathVariable Integer id,
                                            @RequestParam(required = false) Boolean activeOnly,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return loanService.findMemberLoans(id, activeOnly, SecurityUtils.currentUser(), page, size);
    }

    @PostMapping
    public ResponseEntity<MemberResponse> register(@Valid @RequestBody MemberCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(memberService.register(request, SecurityUtils.currentUserId()));
    }

    @PutMapping("/{id}")
    public MemberResponse update(@PathVariable Integer id, @Valid @RequestBody MemberUpdateRequest request) {
        return memberService.update(id, request);
    }

    @PatchMapping("/{id}/status")
    public MemberResponse updateStatus(@PathVariable Integer id,
                                       @Valid @RequestBody AccountStatusUpdateRequest request) {
        return memberService.updateStatus(id, request, SecurityUtils.currentUserId());
    }
}
