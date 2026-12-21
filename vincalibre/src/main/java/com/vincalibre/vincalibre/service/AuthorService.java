package com.vincalibre.vincalibre.service;

import com.vincalibre.vincalibre.dto.catalog.AuthorRequest;
import com.vincalibre.vincalibre.dto.catalog.AuthorResponse;
import com.vincalibre.vincalibre.dto.common.PageResponse;
import com.vincalibre.vincalibre.exception.BusinessRuleException;
import com.vincalibre.vincalibre.exception.ResourceNotFoundException;
import com.vincalibre.vincalibre.model.Author;
import com.vincalibre.vincalibre.repository.AuthorRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthorService {

    private final AuthorRepository authorRepository;

    public AuthorService(AuthorRepository authorRepository) {
        this.authorRepository = authorRepository;
    }

    public PageResponse<AuthorResponse> search(String query, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        List<AuthorResponse> content = authorRepository.search(query, safeSize, safePage * safeSize)
                .stream().map(AuthorResponse::from).toList();
        long total = authorRepository.count(query);
        return PageResponse.of(content, safePage, safeSize, total);
    }

    public AuthorResponse findById(Integer authorId) {
        Author author = authorRepository.findById(authorId)
                .orElseThrow(() -> new ResourceNotFoundException("Author not found: " + authorId));
        return AuthorResponse.from(author);
    }

    @Transactional
    public AuthorResponse create(AuthorRequest request) {
        return AuthorResponse.from(authorRepository.insert(request.authorName().trim()));
    }

    @Transactional
    public AuthorResponse update(Integer authorId, AuthorRequest request) {
        authorRepository.findById(authorId)
                .orElseThrow(() -> new ResourceNotFoundException("Author not found: " + authorId));
        String name = request.authorName().trim();
        authorRepository.update(authorId, name);
        return new AuthorResponse(authorId, name);
    }

    @Transactional
    public void delete(Integer authorId) {
        authorRepository.findById(authorId)
                .orElseThrow(() -> new ResourceNotFoundException("Author not found: " + authorId));
        if (authorRepository.isReferencedByBooks(authorId)) {
            throw new BusinessRuleException("Cannot delete author because they are linked to existing books.");
        }
        authorRepository.deleteById(authorId);
    }
}
