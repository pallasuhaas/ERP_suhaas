package com.studenthub.student_info_service.controllers;

import com.studenthub.student_info_service.data.model.DocumentScope;
import com.studenthub.student_info_service.data.model.StoredDocument;
import com.studenthub.student_info_service.exception.ResourceNotFoundException;
import com.studenthub.student_info_service.service.DocumentStorageService;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** Documents attached to a student (birth certificate, transfer certificate ...), uploaded in the admin portal. */
@RestController
@RequestMapping("/api/student-documents")
public class StudentDocumentController {

    private final DocumentStorageService service;

    public StudentDocumentController(DocumentStorageService service) {
        this.service = service;
    }

    @GetMapping("/student/{studentId}")
    public List<StoredDocument> list(@PathVariable Long studentId) {
        return service.listForStudent(studentId);
    }

    /** multipart: file, documentType */
    @PostMapping(value = "/student/{studentId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public StoredDocument upload(@PathVariable Long studentId, @RequestParam("file") MultipartFile file,
                                 @RequestParam(required = false) String documentType,
                                 @RequestParam(required = false) String uploadedBy) {
        return service.uploadForStudent(studentId, file, documentType, uploadedBy);
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable Long id) {
        return DocumentController.send(service, studentDoc(id));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(studentDoc(id).getDocumentId());
    }

    /** this endpoint only serves student documents, not the institution library */
    private StoredDocument studentDoc(Long id) {
        StoredDocument d = service.get(id);
        if (d.getScope() != DocumentScope.STUDENT) throw new ResourceNotFoundException("Student document not found with id: " + id);
        return d;
    }
}
