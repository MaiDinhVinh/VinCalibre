package com.vincalibre.vincalibre.model;

import com.vincalibre.vincalibre.model.enums.CopyStatus;

public class BookCopy {

    private Integer copyId;
    private Integer bookId;
    private String inventoryCode;
    private String shelfLocation;
    private CopyStatus copyStatus;

    public BookCopy() {
    }

    public BookCopy(Integer copyId, Integer bookId, String inventoryCode,
                    String shelfLocation, CopyStatus copyStatus) {
        this.copyId = copyId;
        this.bookId = bookId;
        this.inventoryCode = inventoryCode;
        this.shelfLocation = shelfLocation;
        this.copyStatus = copyStatus;
    }

    public Integer getCopyId() { return copyId; }
    public void setCopyId(Integer copyId) { this.copyId = copyId; }

    public Integer getBookId() { return bookId; }
    public void setBookId(Integer bookId) { this.bookId = bookId; }

    public String getInventoryCode() { return inventoryCode; }
    public void setInventoryCode(String inventoryCode) { this.inventoryCode = inventoryCode; }

    public String getShelfLocation() { return shelfLocation; }
    public void setShelfLocation(String shelfLocation) { this.shelfLocation = shelfLocation; }

    public CopyStatus getCopyStatus() { return copyStatus; }
    public void setCopyStatus(CopyStatus copyStatus) { this.copyStatus = copyStatus; }
}
