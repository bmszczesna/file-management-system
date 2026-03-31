package org.system.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.system.model.FileMetadata;
import org.system.service.FileService;

@RestController
@RequestMapping("/api/files")
public class FileController {

    @Autowired
    private FileService fileService;


    // ---------------------------------------------------------
    // 1. LISTA PLIKÓW
    // ---------------------------------------------------------
    @GetMapping("/list")
    public ResponseEntity<?> listFiles(@RequestParam("user") String username) {
        return ResponseEntity.ok(fileService.getUserFiles(username));
    }


    // ---------------------------------------------------------
    // 2. UPLOAD
    // ---------------------------------------------------------
    @PostMapping("/upload")
    public ResponseEntity<String> uploadFile(@RequestParam("file") MultipartFile file,
                                             @RequestParam("user") String username) {
        try {
            fileService.uploadFile(file, username);
            return ResponseEntity.ok("Plik przesłany pomyślnie.");
        } catch (Exception e) {
            return ResponseEntity.status(500).body("Błąd przesyłania: " + e.getMessage());
        }
    }


    // ---------------------------------------------------------
    // 3. DOWNLOAD
    // ---------------------------------------------------------
    @GetMapping("/download/{id}")
    public ResponseEntity<byte[]> download(@PathVariable Long id) {
        FileMetadata meta = fileService.getFileById(id);
        byte[] bytes = fileService.downloadFile(id);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + meta.getFilename() + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(bytes);
    }


    // ---------------------------------------------------------
    // 4. DELETE
    // ---------------------------------------------------------
    @DeleteMapping("/delete/{id}")
    public ResponseEntity<String> delete(@PathVariable Long id,
                                         @RequestParam String user) {

        fileService.deleteFile(id, user);
        return ResponseEntity.ok("Deleted");
    }
}
