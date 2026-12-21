package com.vincalibre.vincalibre.controller;

import com.vincalibre.vincalibre.dto.catalog.BookDetailResponse;
import com.vincalibre.vincalibre.dto.catalog.BookRequest;
import com.vincalibre.vincalibre.dto.common.PageResponse;
import com.vincalibre.vincalibre.dto.copy.BookCopyResponse;
import com.vincalibre.vincalibre.dto.reservation.ReservationResponse;
import com.vincalibre.vincalibre.model.enums.Role;
import com.vincalibre.vincalibre.security.SecurityUtils;
import com.vincalibre.vincalibre.service.BookCopyService;
import com.vincalibre.vincalibre.service.BookService;
import com.vincalibre.vincalibre.service.ReservationService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/books")
public class BookController {

    private final BookService bookService;
    private final BookCopyService bookCopyService;
    private final ReservationService reservationService;

    public BookController(BookService bookService, BookCopyService bookCopyService,
                          ReservationService reservationService) {
        this.bookService = bookService;
        this.bookCopyService = bookCopyService;
        this.reservationService = reservationService;
    }

    @GetMapping
    public PageResponse<BookDetailResponse> search(@RequestParam(required = false) String q,
                                                   @RequestParam(required = false) Integer categoryId,
                                                   @RequestParam(required = false) Boolean availableOnly,
                                                   @RequestParam(defaultValue = "false") boolean includeInactive,
                                                   @RequestParam(defaultValue = "title") String sortBy,
                                                   @RequestParam(defaultValue = "asc") String sortDir,
                                                   @RequestParam(defaultValue = "0") int page,
                                                   @RequestParam(defaultValue = "20") int size) {
        // Members never see inactive titles.
        boolean allowInactive = includeInactive && SecurityUtils.isStaff(SecurityUtils.currentUser());
        return bookService.search(q, categoryId, availableOnly, allowInactive, sortBy, sortDir, page, size);
    }

    @GetMapping("/{id}")
    public BookDetailResponse get(@PathVariable Integer id) {
        return bookService.findById(id);
    }

    @GetMapping("/{id}/copies")
    public List<BookCopyResponse> copies(@PathVariable Integer id) {
        return bookCopyService.findByBookId(id);
    }

    @GetMapping("/{id}/reservations")
    public List<ReservationResponse> queue(@PathVariable Integer id) {
        return reservationService.findQueueForBook(id);
    }

    @PostMapping
    public ResponseEntity<BookDetailResponse> create(@Valid @RequestBody BookRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(bookService.create(request));
    }

    @PutMapping("/{id}")
    public BookDetailResponse update(@PathVariable Integer id, @Valid @RequestBody BookRequest request) {
        return bookService.update(id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Integer id) {
        bookService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
