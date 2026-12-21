package com.vincalibre.vincalibre.model;

import com.vincalibre.vincalibre.model.enums.ReservationStatus;
import java.time.LocalDateTime;

public class Reservation {

    private Integer reservationId;
    private Integer bookId;
    private Integer memberId;
    private LocalDateTime createdAt;
    private ReservationStatus status;
    private LocalDateTime fulfilledAt;

    public Reservation() {
    }

    public Reservation(Integer reservationId, Integer bookId, Integer memberId,
                       LocalDateTime createdAt, ReservationStatus status, LocalDateTime fulfilledAt) {
        this.reservationId = reservationId;
        this.bookId = bookId;
        this.memberId = memberId;
        this.createdAt = createdAt;
        this.status = status;
        this.fulfilledAt = fulfilledAt;
    }

    public Integer getReservationId() { return reservationId; }
    public void setReservationId(Integer reservationId) { this.reservationId = reservationId; }

    public Integer getBookId() { return bookId; }
    public void setBookId(Integer bookId) { this.bookId = bookId; }

    public Integer getMemberId() { return memberId; }
    public void setMemberId(Integer memberId) { this.memberId = memberId; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public ReservationStatus getStatus() { return status; }
    public void setStatus(ReservationStatus status) { this.status = status; }

    public LocalDateTime getFulfilledAt() { return fulfilledAt; }
    public void setFulfilledAt(LocalDateTime fulfilledAt) { this.fulfilledAt = fulfilledAt; }
}
