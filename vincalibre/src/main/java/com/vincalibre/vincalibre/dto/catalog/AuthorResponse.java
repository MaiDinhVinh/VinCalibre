package com.vincalibre.vincalibre.dto.catalog;

import com.vincalibre.vincalibre.model.Author;

public record AuthorResponse(
        Integer authorId,
        String authorName
) {
    public static AuthorResponse from(Author author) {
        return new AuthorResponse(author.getAuthorId(), author.getAuthorName());
    }
}
