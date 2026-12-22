package com.studenthub.student_info_service.service;

import com.studenthub.student_info_service.audit.AuditService;
import com.studenthub.student_info_service.data.model.DocumentCategory;
import com.studenthub.student_info_service.data.model.DocumentScope;
import com.studenthub.student_info_service.data.model.StoredDocument;
import com.studenthub.student_info_service.data.repository.StoredDocumentRepository;
import com.studenthub.student_info_service.data.repository.StudentRepository;
import com.studenthub.student_info_service.exception.ResourceNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Stores uploaded files on disk (app.documents.dir) and their details in stored_document.
 * Files are saved under a generated name, so nothing the user sends ever becomes part of a path.
 * The type is decided by the file's extension AND its first bytes; the browser's content type is not trusted.
 */
@Service
public class DocumentStorageService {

    private static final Logger log = LoggerFactory.getLogger(DocumentStorageService.class);
    static final long MAX_BYTES = 20L * 1024 * 1024;

    /** extension -> content type served on download */
    private static final Map<String, String> TYPES = Map.of(
            "pdf", "application/pdf",
            "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "jpg", "image/jpeg", "jpeg", "image/jpeg", "png", "image/png");
    private static final Set<String> INSTITUTION_EXT = Set.of("pdf", "xlsx", "docx");
    private static final Set<String> STUDENT_EXT = Set.of("pdf", "jpg", "jpeg", "png", "docx");

    private final StoredDocumentRepository repository;
    private final StudentRepository studentRepository;
    private final Path root;
    private final AuditService audit;

    public DocumentStorageService(StoredDocumentRepository repository, StudentRepository studentRepository, AuditService audit,
                                  @Value("${app.documents.dir:./data/documents}") String dir) {
        this.repository = repository;
        this.studentRepository = studentRepository;
        this.audit = audit;
        this.root = Paths.get(dir).toAbsolutePath().normalize();
    }

    public List<StoredDocument> listInstitution(DocumentCategory category, String q) {
        String query = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        return repository.findByScopeOrderByUploadedAtDesc(DocumentScope.INSTITUTION).stream()
                .filter(d -> category == null || d.getCategory() == category)
                .filter(d -> query.isEmpty() || d.getDocumentName().toLowerCase(Locale.ROOT).contains(query)
                        || d.getOriginalFileName().toLowerCase(Locale.ROOT).contains(query))
                .toList();
    }

    public List<StoredDocument> listForStudent(Long studentId) {
        requireStudent(studentId);
        return repository.findByScopeAndStudentIdOrderByUploadedAtDesc(DocumentScope.STUDENT, studentId);
    }

    public StoredDocument get(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Document not found with id: " + id));
    }

    @Transactional
    public StoredDocument uploadInstitution(MultipartFile file, String name, DocumentCategory category, String uploadedBy) {
        if (category == null) throw bad("Choose a category.");
        String ext = check(file, INSTITUTION_EXT, "PDF, Excel (XLSX) or Word (DOCX)");
        StoredDocument d = StoredDocument.builder().scope(DocumentScope.INSTITUTION).category(category)
                .documentName(displayName(name, file)).uploadedBy(clean(uploadedBy, "Management")).build();
        return save(d, file, ext);
    }

    @Transactional
    public StoredDocument uploadForStudent(Long studentId, MultipartFile file, String documentType, String uploadedBy) {
        requireStudent(studentId);
        String ext = check(file, STUDENT_EXT, "PDF, JPG, PNG or Word (DOCX)");
        String type = clean(documentType, "Other");
        if (type.length() > 60) throw bad("Document type is too long.");
        StoredDocument d = StoredDocument.builder().scope(DocumentScope.STUDENT).studentId(studentId).documentType(type)
                .documentName(type + " - " + baseName(file.getOriginalFilename())).uploadedBy(clean(uploadedBy, "Admin")).build();
        if (d.getDocumentName().length() > 150) d.setDocumentName(d.getDocumentName().substring(0, 150));
        return save(d, file, ext);
    }

    /** The file on disk; 404 if the row or the file is gone. */
    public Resource open(StoredDocument d) {
        Path p = root.resolve(d.getStoredName()).normalize();
        if (!p.startsWith(root) || !Files.isReadable(p)) {
            throw new ResourceNotFoundException("The file for '" + d.getDocumentName() + "' is missing on the server.");
        }
        return new FileSystemResource(p);
    }

    @Transactional
    public void delete(Long id) {
        StoredDocument d = get(id);
        repository.delete(d);
        removeFile(d);
        audit.record("document.delete", "Document", id, d.getScope() + ": " + d.getDocumentName());
    }

    /** used when a student is deleted permanently */
    @Transactional
    public int deleteForStudent(Long studentId) {
        List<StoredDocument> docs = repository.findByScopeAndStudentIdOrderByUploadedAtDesc(DocumentScope.STUDENT, studentId);
        repository.deleteAll(docs);
        docs.forEach(this::removeFile);
        return docs.size();
    }

    // ── helpers ──

    private StoredDocument save(StoredDocument d, MultipartFile file, String ext) {
        String stored = UUID.randomUUID() + "." + ext;
        try {
            Files.createDirectories(root);
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, root.resolve(stored), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            log.error("Could not save upload to {}", root, e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "The file could not be saved. Please try again.");
        }
        d.setStoredName(stored);
        d.setOriginalFileName(safeFileName(file.getOriginalFilename(), ext));
        d.setContentType(TYPES.get(ext));
        d.setSizeBytes(file.getSize());
        d.setUploadedAt(LocalDateTime.now());
        try {
            StoredDocument saved = repository.save(d);
            audit.record("document.upload", "Document", saved.getDocumentId(), d.getScope() + ": " + d.getDocumentName()
                    + (d.getStudentId() != null ? " (student " + d.getStudentId() + ")" : ""));
            return saved;
        } catch (RuntimeException e) {
            removeFile(d);
            throw e;
        }
    }

    private String check(MultipartFile file, Set<String> allowed, String allowedText) {
        if (file == null || file.isEmpty()) throw bad("Choose a file to upload.");
        if (file.getSize() > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "The file is larger than 20 MB.");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (!allowed.contains(ext)) throw bad("Only " + allowedText + " files can be uploaded.");
        byte[] head = new byte[8];
        int n;
        try (InputStream in = file.getInputStream()) {
            n = in.readNBytes(head, 0, head.length);
        } catch (IOException e) {
            throw bad("The file could not be read.");
        }
        if (!matches(ext, head, n)) throw bad("The file's contents don't match its ." + ext + " extension.");
        return ext;
    }

    /** first bytes of each format: PDF "%PDF", XLSX/DOCX are zip "PK\3\4", JPEG FF D8 FF, PNG 89 50 4E 47 */
    private static boolean matches(String ext, byte[] h, int n) {
        return switch (ext) {
            case "pdf" -> n >= 4 && h[0] == '%' && h[1] == 'P' && h[2] == 'D' && h[3] == 'F';
            case "xlsx", "docx" -> n >= 4 && h[0] == 'P' && h[1] == 'K' && h[2] == 3 && h[3] == 4;
            case "jpg", "jpeg" -> n >= 3 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF;
            case "png" -> n >= 4 && (h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G';
            default -> false;
        };
    }

    private void requireStudent(Long studentId) {
        if (studentId == null || !studentRepository.existsById(studentId)) {
            throw new ResourceNotFoundException("Student not found with id: " + studentId);
        }
    }

    private void removeFile(StoredDocument d) {
        try {
            if (d.getStoredName() != null) Files.deleteIfExists(root.resolve(d.getStoredName()).normalize());
        } catch (IOException e) {
            log.warn("Could not delete file {} for document {}", d.getStoredName(), d.getDocumentId(), e);
        }
    }

    private static String displayName(String name, MultipartFile file) {
        String n = name == null || name.isBlank() ? baseName(file.getOriginalFilename()) : name.trim();
        if (n.length() > 150) throw bad("Document name is too long (150 characters at most).");
        return n;
    }

    /** "C:\\x\\Fee Structure.pdf" -> "Fee Structure" */
    private static String baseName(String original) {
        String n = original == null ? "document" : original.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1);
        int dot = n.lastIndexOf('.');
        n = dot > 0 ? n.substring(0, dot) : n;
        return n.isBlank() ? "document" : n.trim();
    }

    /** a file name that is safe in a Content-Disposition header */
    private static String safeFileName(String original, String ext) {
        String base = baseName(original).replaceAll("[^A-Za-z0-9 ._()-]", "_");
        if (base.length() > 120) base = base.substring(0, 120);
        return base + "." + ext;
    }

    private static String clean(String v, String fallback) {
        return v == null || v.isBlank() ? fallback : v.trim();
    }

    private static ResponseStatusException bad(String msg) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
    }
}
