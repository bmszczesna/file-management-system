package org.system.service;

import com.azure.storage.blob.BlobClient;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceClient;
import com.azure.storage.blob.BlobServiceClientBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.system.model.FileMetadata;
import org.system.model.LogEntry;
import org.system.repository.FileRepository;
import org.system.repository.LogBookRepository;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

@Service
public class FileService {

    private static final Logger log = LoggerFactory.getLogger(FileService.class);

    @Autowired
    private FileRepository fileRepository;

    @Autowired
    private LogBookRepository logBookRepository;

    @Value("${azure.storage.connection-string}")
    private String connectionString;

    @Value("${azure.storage.container-name}")
    private String containerName;


    // ---------------------------------------------------------
    // 1. UPLOAD
    // ---------------------------------------------------------
    public void uploadFile(MultipartFile file, String username) throws IOException {

        log.info("=== UPLOAD STARTED ===");
        log.info("User: {}", username);
        log.info("Original filename: {}", file.getOriginalFilename());

        BlobServiceClient blobServiceClient = new BlobServiceClientBuilder()
                .connectionString(connectionString)
                .buildClient();

        BlobContainerClient containerClient = blobServiceClient.getBlobContainerClient(containerName);

        String originalName = file.getOriginalFilename();
        String uniqueName = UUID.randomUUID() + "_" + originalName;

        log.info("Generated unique filename: {}", uniqueName);

        BlobClient blobClient = containerClient.getBlobClient(uniqueName);

        try (var inputStream = file.getInputStream()) {
            log.info("Uploading file to Azure Blob Storage...");
            blobClient.upload(inputStream, file.getSize(), true);
            log.info("Blob upload: SUCCESS");
        }

        double sizeInMb = file.getSize() / (1024.0 * 1024.0);
        String sizeStr = String.format("%.2f MB", sizeInMb);

        log.info("Saving metadata in Azure SQL...");

        FileMetadata metadata = new FileMetadata(
                originalName,
                uniqueName,
                sizeStr,
                username
        );

        fileRepository.save(metadata);
        log.info("Metadata saved with ID: {}", metadata.getId());

        log.info("Writing LogBook entry...");
        logBookRepository.save(new LogEntry(username, "UPLOAD_SUCCESS: " + originalName));
        log.info("LogBook entry saved.");

        log.info("=== UPLOAD COMPLETED ===");
    }


    // ---------------------------------------------------------
    // 2. LISTA
    // ---------------------------------------------------------
    public List<FileMetadata> getUserFiles(String username) {
        return fileRepository.findByOwner(username);
    }


    // ---------------------------------------------------------
    // 3. DOWNLOAD
    // ---------------------------------------------------------
    public byte[] downloadFile(Long id) {

        log.info("=== DOWNLOAD STARTED ===");

        FileMetadata meta = getFileById(id);
        log.info("Requested download of file: {}", meta.getFilename());

        String blobName = extractBlobName(meta.getUrl());
        log.info("Blob name resolved as: {}", blobName);

        BlobServiceClient blobServiceClient = new BlobServiceClientBuilder()
                .connectionString(connectionString)
                .buildClient();

        BlobContainerClient containerClient = blobServiceClient.getBlobContainerClient(containerName);
        BlobClient blobClient = containerClient.getBlobClient(blobName);

        ByteArrayOutputStream output = new ByteArrayOutputStream();

        log.info("Downloading from Azure Blob...");
        blobClient.download(output);
        log.info("Download complete. Bytes read: {}", output.size());

        log.info("=== DOWNLOAD COMPLETED ===");
        return output.toByteArray();
    }


    // ---------------------------------------------------------
    // 4. DELETE
    // ---------------------------------------------------------
    public void deleteFile(Long id, String username) {

        log.info("=== DELETE STARTED ===");

        FileMetadata meta = getFileById(id);
        log.info("User {} requested delete of file: {}", username, meta.getFilename());

        String blobName = extractBlobName(meta.getUrl());
        log.info("Blob name resolved as: {}", blobName);

        BlobServiceClient blobServiceClient = new BlobServiceClientBuilder()
                .connectionString(connectionString)
                .buildClient();

        BlobContainerClient containerClient = blobServiceClient.getBlobContainerClient(containerName);
        BlobClient blobClient = containerClient.getBlobClient(blobName);

        if (blobClient.exists()) {
            log.info("Blob exists in Azure. Deleting...");
            blobClient.delete();
            log.info("Blob deleted.");
        } else {
            log.warn("Blob NOT found in Azure. Skipping blob-delete operation.");
        }

        fileRepository.delete(meta);
        log.info("Metadata entry removed from SQL.");

        logBookRepository.save(new LogEntry(username, "DELETE_SUCCESS: " + meta.getFilename()));
        log.info("LogBook entry saved.");

        log.info("=== DELETE COMPLETED ===");
    }


    // ---------------------------------------------------------
    // 5. Pobranie rekordu
    // ---------------------------------------------------------
    public FileMetadata getFileById(Long id) {
        return fileRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("File not found"));
    }


    // ---------------------------------------------------------
    // 6. Naprawianie formatu URL blob'a
    // ---------------------------------------------------------
    private String extractBlobName(String url) {

        if (url == null || url.isEmpty()) return url;

        if (url.startsWith("http")) {
            return url.substring(url.lastIndexOf("/") + 1);
        }

        return url;
    }
}
