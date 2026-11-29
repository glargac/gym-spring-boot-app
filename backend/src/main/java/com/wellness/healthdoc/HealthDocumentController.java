package com.wellness.healthdoc;

import com.wellness.healthdoc.HealthDocumentViews.Detail;
import com.wellness.healthdoc.HealthDocumentViews.Summary;
import com.wellness.security.OwnerOnly;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Every endpoint is @OwnerOnly: not even an ADMIN may read someone's health documents. */
@RestController
@RequestMapping("/api/users/{userId}/health-documents")
public class HealthDocumentController {

    private final HealthDocumentService service;

    public HealthDocumentController(HealthDocumentService service) {
        this.service = service;
    }

    /** 202 Accepted: the file was received, text extraction continues in the background. Poll GET until the status changes. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    @OwnerOnly
    public Summary upload(@PathVariable Long userId, @RequestParam("file") MultipartFile file) {
        return service.upload(userId, file);
    }

    @GetMapping
    @OwnerOnly
    public List<Summary> list(@PathVariable Long userId) {
        return service.list(userId);
    }

    @GetMapping("/{documentId}")
    @OwnerOnly
    public Detail get(@PathVariable Long userId, @PathVariable Long documentId) {
        return service.get(userId, documentId);
    }

    @DeleteMapping("/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @OwnerOnly
    public void delete(@PathVariable Long userId, @PathVariable Long documentId) {
        service.delete(userId, documentId);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @OwnerOnly
    public void deleteAll(@PathVariable Long userId) {
        service.deleteAll(userId);
    }
}
