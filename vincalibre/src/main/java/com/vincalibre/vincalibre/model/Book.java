package com.vincalibre.vincalibre.model;

public class Book {

    private Integer bookId;
    private String isbn;
    private String title;
    private Short publicationYear;
    private Integer categoryId;
    private boolean active;

    public Book() {
    }

    public Book(Integer bookId, String isbn, String title, Short publicationYear,
                Integer categoryId, boolean active) {
        this.bookId = bookId;
        this.isbn = isbn;
        this.title = title;
        this.publicationYear = publicationYear;
        this.categoryId = categoryId;
        this.active = active;
    }

    public Integer getBookId() { return bookId; }
    public void setBookId(Integer bookId) { this.bookId = bookId; }

    public String getIsbn() { return isbn; }
    public void setIsbn(String isbn) { this.isbn = isbn; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public Short getPublicationYear() { return publicationYear; }
    public void setPublicationYear(Short publicationYear) { this.publicationYear = publicationYear; }

    public Integer getCategoryId() { return categoryId; }
    public void setCategoryId(Integer categoryId) { this.categoryId = categoryId; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
