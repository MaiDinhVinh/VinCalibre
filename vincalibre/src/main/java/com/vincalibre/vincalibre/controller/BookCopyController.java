package com.vincalibre.vincalibre.controller;

import com.vincalibre.vincalibre.dto.common.PageResponse;
import com.vincalibre.vincalibre.dto.copy.BookCopyRequest;
import com.vincalibre.vincalibre.dto.copy.BookCopyResponse;
import com.vincalibre.vincalibre.dto.copy.BookCopyUpdateRequest;
import com.vincalibre.vincalibre.dto.copy.CopyStatusUpdateRequest;
import com.vincalibre.vincalibre.model.enums.CopyStatus;
import com.vincalibre.vincalibre.security.SecurityUtils;
import com.vincalibre.vincalibre.service.BookCopyService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/copies")
public class BookCopyController {

    private final BookCopyService bookCopyService;

    public BookCopyController(BookCopyService bookCopyService) {
        this.bookCopyService = bookCopyService;
    }

    @GetMapping
    public PageResponse<BookCopyResponse> search(@RequestParam(required = false) Integer bookId,
                                                 @RequestParam(required = false) String inventoryCode,
                                                 @RequestParam(required = false) CopyStatus copyStatus,
                                                 @RequestParam(required = false) Boolean availableOnly,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "20") int size) {
        return bookCopyService.search(bookId, inventoryCode, copyStatus, availableOnly, page, size);
    }

    @GetMapping("/{id}")
    public BookCopyResponse get(@PathVariable Integer id) {
        return bookCopyService.findById(id);
    }

    @PostMapping
    public ResponseEntity<BookCopyResponse> create(@Valid @RequestBody BookCopyRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(bookCopyService.create(request));
    }

    @PutMapping("/{id}")
    public BookCopyResponse update(@PathVariable Integer id, @Valid @RequestBody BookCopyUpdateRequest request) {
        return bookCopyService.updateDetails(id, request);
    }

    @PatchMapping("/{id}/status")
    public BookCopyResponse updateStatus(@PathVariable Integer id,
                                         @Valid @RequestBody CopyStatusUpdateRequest request) {
        return bookCopyService.updateStatus(id, request.copyStatus(), SecurityUtils.currentUserId());
    }
}
