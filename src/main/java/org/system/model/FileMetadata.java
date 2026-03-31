package org.system.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "files")
public class FileMetadata {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String filename;
    private String url;
    private String size;
    private String owner;
    private LocalDateTime uploadDate;

    public FileMetadata() {}

    public FileMetadata(String filename, String url, String size, String owner) {
        this.filename = filename;
        this.url = url;
        this.size = size;
        this.owner = owner;
        this.uploadDate = LocalDateTime.now();
    }

    // Gettery
    public Long getId() {return id;}
    public String getFilename() { return filename; }
    public String getUrl() { return url; }
    public String getSize() { return size; }
    public String getOwner() { return owner; }
    public LocalDateTime getUploadDate() { return uploadDate; }
}