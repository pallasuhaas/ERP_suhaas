package com.studenthub.student_info_service.controllers;

import com.studenthub.student_info_service.data.model.DocumentCategory;
import com.studenthub.student_info_service.data.model.DocumentScope;
import com.studenthub.student_info_service.exception.ResourceNotFoundException;
import com.studenthub.student_info_service.data.model.StoredDocument;
import com.studenthub.student_info_service.service.DocumentStorageService;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** The institution document library shown on the management Documents & Reports page. */
@RestController
@RequestMapping("/api/documents")
public class DocumentController {

    private final DocumentStorageService service;

    public DocumentController(DocumentStorageService service) {
        this.service = service;
    }

    @GetMapping
    public List<StoredDocument> list(@RequestParam(required = false) DocumentCategory category,
                                     @RequestParam(required = false) String q) {
        return service.listInstitution(category, q);
    }

    /** multipart: file, name (optional, defaults to the file name), category, uploadedBy (optional) */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public StoredDocument upload(@RequestParam("file") MultipartFile file,
                                 @RequestParam(required = false) String name,
                                 @RequestParam(required = false) DocumentCategory category,
                                 @RequestParam(required = false) String uploadedBy) {
        return service.uploadInstitution(file, name, category, uploadedBy);
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable Long id) {
        return send(service, libraryDoc(id));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(libraryDoc(id).getDocumentId());
    }

    /** these endpoints only serve the institution library, not student documents */
    private StoredDocument libraryDoc(Long id) {
        StoredDocument d = service.get(id);
        if (d.getScope() != DocumentScope.INSTITUTION) throw new ResourceNotFoundException("Document not found with id: " + id);
        return d;
    }

    static ResponseEntity<Resource> send(DocumentStorageService service, StoredDocument d) {
        Resource file = service.open(d);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(d.getContentType()))
                .contentLength(d.getSizeBytes())
                // stored names are plain ASCII (see DocumentStorageService.safeFileName), so no charset encoding is
                // needed; with a charset Spring emits an RFC 2047 "=?UTF-8?Q?...?=" name that browsers show literally
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(d.getOriginalFileName()).build().toString())
                .body(file);
    }
}
