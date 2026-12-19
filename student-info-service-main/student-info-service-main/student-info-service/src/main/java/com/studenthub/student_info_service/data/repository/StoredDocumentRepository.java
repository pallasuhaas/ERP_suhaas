package com.studenthub.student_info_service.data.repository;

import com.studenthub.student_info_service.data.model.DocumentScope;
import com.studenthub.student_info_service.data.model.StoredDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StoredDocumentRepository extends JpaRepository<StoredDocument, Long> {
    List<StoredDocument> findByScopeOrderByUploadedAtDesc(DocumentScope scope);

    List<StoredDocument> findByScopeAndStudentIdOrderByUploadedAtDesc(DocumentScope scope, Long studentId);
}
