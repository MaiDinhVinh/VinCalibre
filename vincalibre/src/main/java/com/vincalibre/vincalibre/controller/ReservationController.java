package com.vincalibre.vincalibre.controller;

import com.vincalibre.vincalibre.dto.common.PageResponse;
import com.vincalibre.vincalibre.dto.reservation.ReservationRequest;
import com.vincalibre.vincalibre.dto.reservation.ReservationResponse;
import com.vincalibre.vincalibre.model.enums.ReservationStatus;
import com.vincalibre.vincalibre.security.SecurityUtils;
import com.vincalibre.vincalibre.service.ReservationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reservations")
public class ReservationController {

    private final ReservationService reservationService;

    public ReservationController(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    @GetMapping
    public PageResponse<ReservationResponse> search(@RequestParam(required = false) Integer bookId,
                                                    @RequestParam(required = false) Integer memberId,
                                                    @RequestParam(required = false) ReservationStatus status,
                                                    @RequestParam(defaultValue = "0") int page,
                                                    @RequestParam(defaultValue = "20") int size) {
        return reservationService.search(bookId, memberId, status, page, size);
    }

    @GetMapping("/my")
    public PageResponse<ReservationResponse> mine(@RequestParam(required = false) ReservationStatus status,
                                                  @RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "20") int size) {
        return reservationService.findForMember(SecurityUtils.currentUserId(), status, page, size);
    }

    @PostMapping
    public ResponseEntity<ReservationResponse> create(@Valid @RequestBody ReservationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(reservationService.create(request, SecurityUtils.currentUser()));
    }

    @PostMapping("/{id}/cancel")
    public ReservationResponse cancel(@PathVariable Integer id) {
        return reservationService.cancel(id, SecurityUtils.currentUser());
    }
}
