package com.studenthub.student_info_service.data.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** A teacher or non-teaching staff member. Created and maintained by the admin; read by management Staff Analytics. */
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Entity
@Table(name = "staff")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Staff {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "staff_id")
    private Long staffId;

    @Column(name = "employee_code", nullable = false, unique = true, length = 30)
    @NotBlank
    @Size(max = 30)
    private String employeeCode;

    @Column(name = "first_name", nullable = false, length = 100)
    @NotBlank
    @Size(max = 100)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 100)
    @NotBlank
    @Size(max = 100)
    private String lastName;

    @Column(name = "gender", length = 20)
    @Size(max = 20)
    private String gender;

    @Column(name = "phone", nullable = false, length = 15)
    @NotBlank
    @Pattern(regexp = "\\d{10}", message = "must be 10 digits")
    private String phone;

    @Column(name = "email", length = 120)
    @Email
    @Size(max = 120)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(name = "staff_type", nullable = false, length = 20, columnDefinition = "varchar(20)")
    @NotNull
    private StaffType staffType;

    @Column(name = "department", nullable = false, length = 60)
    @NotBlank
    @Size(max = 60)
    private String department;

    @Column(name = "designation", nullable = false, length = 60)
    @NotBlank
    @Size(max = 60)
    private String designation;

    @Column(name = "joining_date", nullable = false)
    @NotNull
    @PastOrPresent(message = "cannot be in the future")
    private LocalDate joiningDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20, columnDefinition = "varchar(20)")
    private StaffStatus status;

    /** Set only by "mark as left"; cleared on rejoin. Not editable via PUT. */
    @Column(name = "exit_date")
    private LocalDate exitDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "exit_reason", length = 20, columnDefinition = "varchar(20)")
    private StaffExitReason exitReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** A blank email means "none" (validated as an address only when something is entered). */
    public void setEmail(String email) {
        this.email = email == null || email.isBlank() ? null : email.trim();
    }

    @PrePersist
    public void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = this.createdAt;
        if (this.status == null) this.status = StaffStatus.ACTIVE;
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
