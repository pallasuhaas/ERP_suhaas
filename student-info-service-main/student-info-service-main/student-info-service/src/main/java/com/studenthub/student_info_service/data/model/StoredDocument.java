package com.studenthub.student_info_service.data.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** An uploaded file. The bytes live on disk under app.documents.dir as storedName; this row holds the details. */
@Entity
@Table(name = "stored_document", indexes = @Index(name = "idx_stored_document_student", columnList = "student_id"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StoredDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "document_id")
    private Long documentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope", nullable = false, length = 20, columnDefinition = "varchar(20)")
    private DocumentScope scope;

    /** institution documents only */
    @Enumerated(EnumType.STRING)
    @Column(name = "category", length = 30, columnDefinition = "varchar(30)")
    private DocumentCategory category;

    /** student documents only, e.g. "Birth Certificate" */
    @Column(name = "document_type", length = 60)
    private String documentType;

    @Column(name = "student_id")
    private Long studentId;

    @Column(name = "document_name", nullable = false, length = 150)
    private String documentName;

    @Column(name = "original_file_name", nullable = false, length = 255)
    private String originalFileName;

    @Column(name = "content_type", nullable = false, length = 120)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private Long sizeBytes;

    /** generated file name on disk; never shown to clients */
    @JsonIgnore
    @Column(name = "stored_name", nullable = false, unique = true, length = 80)
    private String storedName;

    @Column(name = "uploaded_by", length = 60)
    private String uploadedBy;

    @Column(name = "uploaded_at", nullable = false)
    private LocalDateTime uploadedAt;

    /** file extension in upper case (PDF, XLSX ...), for the UI's format filter */
    public String getFormat() {
        int dot = originalFileName == null ? -1 : originalFileName.lastIndexOf('.');
        return dot < 0 ? "" : originalFileName.substring(dot + 1).toUpperCase();
    }
}
