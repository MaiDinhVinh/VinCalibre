package com.vincalibre.vincalibre.service;

import com.vincalibre.vincalibre.dto.catalog.BookDetailResponse;
import com.vincalibre.vincalibre.dto.catalog.BookRequest;
import com.vincalibre.vincalibre.dto.common.PageResponse;
import com.vincalibre.vincalibre.exception.BusinessRuleException;
import com.vincalibre.vincalibre.exception.DuplicateResourceException;
import com.vincalibre.vincalibre.exception.ResourceNotFoundException;
import com.vincalibre.vincalibre.model.Book;
import com.vincalibre.vincalibre.repository.AuthorRepository;
import com.vincalibre.vincalibre.repository.BookRepository;
import com.vincalibre.vincalibre.repository.CategoryRepository;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BookService {

    private final BookRepository bookRepository;
    private final CategoryRepository categoryRepository;
    private final AuthorRepository authorRepository;

    public BookService(BookRepository bookRepository,
                       CategoryRepository categoryRepository,
                       AuthorRepository authorRepository) {
        this.bookRepository = bookRepository;
        this.categoryRepository = categoryRepository;
        this.authorRepository = authorRepository;
    }

    public PageResponse<BookDetailResponse> search(String query, Integer categoryId, Boolean availableOnly,
                                                   boolean includeInactive, String sortBy, String sortDir,
                                                   int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        List<BookDetailResponse> items = bookRepository.search(
                query, categoryId, availableOnly, includeInactive, sortBy, sortDir, safeSize, safePage * safeSize);
        long total = bookRepository.count(query, categoryId, availableOnly, includeInactive);
        return PageResponse.of(items, safePage, safeSize, total);
    }

    public BookDetailResponse findById(Integer bookId) {
        return bookRepository.findDetailById(bookId)
                .orElseThrow(() -> new ResourceNotFoundException("Book not found: " + bookId));
    }

    @Transactional
    public BookDetailResponse create(BookRequest request) {
        String isbn = normalizeIsbn(request.isbn());
        if (isbn != null && bookRepository.existsByIsbn(isbn)) {
            throw new DuplicateResourceException("A book with ISBN '" + isbn + "' already exists.");
        }
        validateCategoryAndAuthors(request.categoryId(), request.authorIds());

        Book book = new Book(
                null,
                isbn,
                request.title().trim(),
                request.publicationYear(),
                request.categoryId(),
                request.active() == null || request.active()
        );
        Integer bookId = bookRepository.insert(book);
        bookRepository.replaceAuthors(bookId, request.authorIds());
        return findById(bookId);
    }

    @Transactional
    public BookDetailResponse update(Integer bookId, BookRequest request) {
        Book existing = bookRepository.findEntityById(bookId)
                .orElseThrow(() -> new ResourceNotFoundException("Book not found: " + bookId));

        String isbn = normalizeIsbn(request.isbn());
        if (isbn != null && bookRepository.existsByIsbnAndIdNot(isbn, bookId)) {
            throw new DuplicateResourceException("A book with ISBN '" + isbn + "' already exists.");
        }
        validateCategoryAndAuthors(request.categoryId(), request.authorIds());

        existing.setIsbn(isbn);
        existing.setTitle(request.title().trim());
        existing.setPublicationYear(request.publicationYear());
        existing.setCategoryId(request.categoryId());
        if (request.active() != null) {
            existing.setActive(request.active());
        }

        bookRepository.update(existing);
        bookRepository.replaceAuthors(bookId, request.authorIds());
        return findById(bookId);
    }

    @Transactional
    public void delete(Integer bookId) {
        bookRepository.findEntityById(bookId)
                .orElseThrow(() -> new ResourceNotFoundException("Book not found: " + bookId));
        if (bookRepository.hasCopiesOrReservations(bookId)) {
            throw new BusinessRuleException(
                    "Cannot delete book referenced by copies or reservations. Mark the book inactive instead.");
        }
        bookRepository.deleteById(bookId);
    }

    private void validateCategoryAndAuthors(Integer categoryId, List<Integer> authorIds) {
        categoryRepository.findById(categoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found: " + categoryId));
        Set<Integer> uniqueAuthors = new LinkedHashSet<>(authorIds);
        if (authorRepository.countByIds(uniqueAuthors) != uniqueAuthors.size()) {
            throw new ResourceNotFoundException("One or more specified authors do not exist.");
        }
    }

    private String normalizeIsbn(String isbn) {
        return (isbn == null || isbn.isBlank()) ? null : isbn.trim();
    }
}
