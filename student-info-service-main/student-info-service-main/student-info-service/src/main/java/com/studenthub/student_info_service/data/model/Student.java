package com.studenthub.student_info_service.data.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Entity
@Table(name = "student")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Student {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "student_id")
    private Long studentId;

    @Column(name = "first_name", nullable = false, length = 100)
    @NotBlank
    @Size(max = 100)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 100)
    @NotBlank
    @Size(max = 100)
    private String lastName;

    @Column(name = "date_of_birth", nullable = false)
    @NotNull
    @Past(message = "must be in the past")
    private LocalDate dateOfBirth;

    @Column(name = "gender", nullable = false, length = 20)
    @NotBlank
    @Size(max = 20)
    private String gender;

    @Column(name = "admission_number", nullable = false, unique = true, length = 50)
    @NotBlank
    @Size(max = 50)
    private String admissionNumber;

    @Column(name = "admission_date", nullable = false)
    @NotNull
    @PastOrPresent(message = "cannot be in the future")
    private LocalDate admissionDate;

    @Column(name = "grade_level", nullable = false, length = 50)
    @NotBlank
    @Size(max = 50)
    private String gradeLevel;

    @Column(name = "section", length = 50)
    @Size(max = 50)
    private String section;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private StudentStatus status;

    /** Set when the student leaves (status INACTIVE or TRANSFERRED); cleared on re-admission. Not editable via PUT. */
    @Column(name = "exit_date")
    private LocalDate exitDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "exit_reason", length = 20, columnDefinition = "varchar(20)")
    private ExitReason exitReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    public void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
        if (this.status == null) {
            this.status = StudentStatus.ACTIVE;
        }
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}